"""Dịch vụ rule_governance: tạo/sửa/submit/duyệt quy tắc, bundle (MCS-01–04).

Vòng đời canonical v1.1 (DEC-17/18/24): DRAFT -> submit -> PENDING_APPROVAL
-> APPROVE/REJECT; APPROVED chưa vào runtime cho tới khi bundle chứa nó
được build (DRAFT) rồi activate riêng bởi người khác người build. Người
tạo/sửa không tự duyệt (4 mắt bắt buộc, không phụ thuộc cấu hình).
"""
from __future__ import annotations

import hashlib
import json

from django.db import transaction
from django.utils import timezone

from apps.common.errors import MachineServiceError, conflict, not_found
from apps.data_governance.services import record_audit

from .models import (RuleBundle, RuleBundleItem, RuleDefinition, RuleReview,
                     RuleRevision)

MAX_RULE_CONTENT_BYTES = 64 * 1024


def _content_hash(content: dict) -> str:
    """Hash nội dung chuẩn hóa để bundle/revision bất biến kiểm chứng được."""
    canonical = json.dumps(content, sort_keys=True, ensure_ascii=False)
    return hashlib.sha256(canonical.encode()).hexdigest()


def _validate_content(content: dict) -> None:
    """Chặn nội dung rỗng/quá dài; kiểm định sâu (prompt injection) ở bước duyệt."""
    if not isinstance(content, dict) or not content:
        raise MachineServiceError("INVALID_RULE_CONTENT", "Nội dung quy tắc rỗng.")
    if len(json.dumps(content, ensure_ascii=False).encode()) > MAX_RULE_CONTENT_BYTES:
        raise MachineServiceError("INVALID_RULE_CONTENT", "Nội dung quy tắc quá dài.")


@transaction.atomic
def create_rule(actor_subject: str, rule_key: str, rule_type: str, name: str,
                content: dict, priority: int, model_compatibility: list,
                reason: str) -> RuleRevision:
    """Tạo quy tắc mới ở DRAFT revision 1 (MCS-01); chưa duyệt thì không vào runtime."""
    _validate_content(content)
    if RuleDefinition.objects.filter(rule_key=rule_key, scope="SYSTEM").exists():
        raise conflict("RULE_KEY_EXISTS", "ruleKey đã tồn tại trong scope SYSTEM.")
    definition = RuleDefinition.objects.create(
        rule_key=rule_key, rule_type=rule_type, name=name)
    revision = RuleRevision.objects.create(
        definition=definition, revision_no=1, content=content, priority=priority,
        model_compatibility=model_compatibility or [],
        content_hash=_content_hash(content), created_by_subject=actor_subject,
        reason=reason or "")
    record_audit("rule.created", actor_subject=actor_subject,
                 resource_type="rule", resource_id=definition.id,
                 detail={"ruleKey": rule_key, "revisionNo": 1})
    return revision


@transaction.atomic
def update_rule_revision(actor_subject: str, rule_id, revision_no: int,
                         content: dict, priority: int, reason: str) -> RuleRevision:
    """Sửa quy tắc (MCS-02): DRAFT sửa tại chỗ có kiểm soát; bản đã duyệt thì
    fork revision DRAFT kế tiếp, không ghi đè bản đang phục vụ runtime."""
    _validate_content(content)
    definition = RuleDefinition.objects.select_for_update().filter(id=rule_id).first()
    if definition is None:
        raise not_found("Không tìm thấy quy tắc.")
    base = definition.revisions.select_for_update().filter(revision_no=revision_no).first()
    if base is None:
        raise not_found("Không tìm thấy revision quy tắc.")
    if base.status == RuleRevision.Status.PENDING_APPROVAL:
        raise conflict("INVALID_REVIEW_STATE",
                       "Revision đang chờ duyệt, không sửa đồng thời được.")
    if base.status == RuleRevision.Status.DRAFT:
        base.content = content
        base.priority = priority
        base.content_hash = _content_hash(content)
        base.reason = reason or base.reason
        # Người sửa cuối không tự duyệt bản mình vừa sửa (4 mắt).
        base.created_by_subject = actor_subject
        base.save(update_fields=["content", "priority", "content_hash",
                                 "reason", "created_by_subject", "updated_at"])
        record_audit("rule.revision_updated", actor_subject=actor_subject,
                     resource_type="rule", resource_id=definition.id,
                     detail={"revisionNo": base.revision_no})
        return base
    next_no = (definition.revisions.order_by("-revision_no")
               .values_list("revision_no", flat=True).first() or 0) + 1
    revision = RuleRevision.objects.create(
        definition=definition, revision_no=next_no, content=content,
        priority=priority, model_compatibility=base.model_compatibility,
        content_hash=_content_hash(content), created_by_subject=actor_subject,
        reason=reason or "")
    record_audit("rule.revision_forked", actor_subject=actor_subject,
                 resource_type="rule", resource_id=definition.id,
                 detail={"revisionNo": next_no, "baseRevisionNo": revision_no})
    return revision


@transaction.atomic
def submit_rule_revision(actor_subject: str, rule_id, revision_no: int) -> RuleRevision:
    """Chuyển DRAFT -> PENDING_APPROVAL (transition đặc tả chưa đặt endpoint)."""
    revision = _get_revision(rule_id, revision_no, lock=True)
    if revision.status != RuleRevision.Status.DRAFT:
        raise conflict("INVALID_REVIEW_STATE", "Chỉ revision DRAFT mới submit được.")
    revision.status = RuleRevision.Status.PENDING_APPROVAL
    revision.save(update_fields=["status", "updated_at"])
    record_audit("rule.revision_submitted", actor_subject=actor_subject,
                 resource_type="rule", resource_id=rule_id,
                 detail={"revisionNo": revision_no})
    return revision


def _get_revision(rule_id, revision_no: int, lock: bool = False) -> RuleRevision:
    """Lấy revision theo rule + số revision, 404 nếu không có."""
    queryset = RuleRevision.objects.select_for_update() if lock \
        else RuleRevision.objects
    revision = queryset.filter(
        definition_id=rule_id, revision_no=revision_no).first()
    if revision is None:
        raise not_found("Không tìm thấy revision quy tắc.")
    return revision


@transaction.atomic
def review_rule_revision(actor_subject: str, rule_id, revision_no: int,
                         decision: str, comment: str) -> RuleReview:
    """Duyệt/từ chối revision (MCS-03). Bản duyệt không tự bật lên model:
    runtime chỉ dùng khi bundle chứa revision được kích hoạt riêng."""
    revision = _get_revision(rule_id, revision_no, lock=True)
    if revision.status != RuleRevision.Status.PENDING_APPROVAL:
        raise conflict("INVALID_REVIEW_STATE",
                       "Revision không ở trạng thái chờ duyệt.")
    if revision.created_by_subject == actor_subject:
        raise MachineServiceError(
            "FOUR_EYES_VIOLATION", "Người tạo/sửa không tự duyệt quy tắc của mình.",
            http_status=403)
    if decision not in ("APPROVE", "REJECT"):
        raise MachineServiceError("VALIDATION_ERROR", "decision phải là APPROVE hoặc REJECT.",
                                  http_status=400)
    review = RuleReview.objects.create(
        revision=revision, reviewer_subject=actor_subject,
        decision=decision, comment=comment or "")
    revision.status = (RuleRevision.Status.APPROVED if decision == "APPROVE"
                       else RuleRevision.Status.REJECTED)
    revision.save(update_fields=["status", "updated_at"])
    record_audit("rule.revision_reviewed", actor_subject=actor_subject,
                 resource_type="rule", resource_id=rule_id,
                 detail={"revisionNo": revision_no, "decision": decision})
    return review


def _approved_revisions_for_capability(capability: str) -> list:
    """Revision APPROVED mới nhất mỗi rule, đúng hiệu lực và capability.

    Bản APPROVED cũ bị bản mới thay thế không vào bundle; DRAFT/PENDING/
    REJECTED không bao giờ vào runtime (KR-02 áp cho rules, DEC-17).
    """
    now = timezone.now()
    approved = (RuleRevision.objects.filter(
        status=RuleRevision.Status.APPROVED, definition__scope="SYSTEM")
        .select_related("definition").order_by(
            "definition_id", "-revision_no"))
    latest: dict = {}
    for revision in approved:
        if revision.effective_from and revision.effective_from > now:
            continue
        if revision.model_compatibility \
                and capability not in revision.model_compatibility:
            continue
        latest.setdefault(revision.definition_id, revision)
    return sorted(latest.values(),
                  key=lambda r: (-r.priority, r.definition.rule_key))


@transaction.atomic
def build_bundle(actor_subject: str, capability: str) -> RuleBundle:
    """Dựng bundle DRAFT từ revision APPROVED (MCS-04); chưa phục vụ runtime.

    Xung đột priority: sắp priority giảm dần rồi ruleKey — quy ước ứng viên
    chờ Owner chốt tie-break chính thức (ghi blocker, không tự coi là luật).
    """
    if not (capability or "").strip():
        raise MachineServiceError("VALIDATION_ERROR",
                                  "capability là bắt buộc.", http_status=400)
    approved = _approved_revisions_for_capability(capability)
    if not approved:
        raise MachineServiceError("ACTIVE_BUNDLE_NOT_FOUND",
                                  "Chưa có quy tắc đã duyệt cho capability này.",
                                  http_status=404)
    bundle_hash = _content_hash({
        "capability": capability,
        "items": [{"ruleKey": r.definition.rule_key, "revisionNo": r.revision_no,
                   "contentHash": r.content_hash} for r in approved]})
    next_version = (RuleBundle.objects.filter(capability=capability)
                    .order_by("-version").values_list("version", flat=True)
                    .first() or 0) + 1
    bundle = RuleBundle.objects.create(
        capability=capability, version=next_version, content_hash=bundle_hash,
        status=RuleBundle.Status.DRAFT, created_by_subject=actor_subject)
    RuleBundleItem.objects.bulk_create(
        [RuleBundleItem(bundle=bundle, revision=r) for r in approved])
    record_audit("rule.bundle_built", actor_subject=actor_subject,
                 resource_type="rule_bundle", resource_id=bundle.id,
                 detail={"capability": capability, "version": next_version,
                         "itemCount": len(approved)})
    return bundle


@transaction.atomic
def activate_bundle(actor_subject: str, bundle_id) -> RuleBundle:
    """Kích hoạt bundle DRAFT nguyên tử: retire ACTIVE cũ trong cùng giao dịch.

    Người kích hoạt khác người build (4 mắt); APPROVE revision không tự
    kích hoạt bundle (DEC-18/24).
    """
    bundle = RuleBundle.objects.select_for_update().filter(id=bundle_id).first()
    if bundle is None:
        raise not_found("Không tìm thấy rule bundle.")
    if bundle.created_by_subject and bundle.created_by_subject == actor_subject:
        raise MachineServiceError(
            "FOUR_EYES_VIOLATION",
            "Người build bundle không tự kích hoạt bundle của mình.",
            http_status=403)
    if bundle.status != RuleBundle.Status.DRAFT:
        raise conflict("INVALID_BUNDLE_STATE",
                       "Chỉ bundle DRAFT mới kích hoạt được.")
    if not bundle.items.exists():
        raise conflict("INVALID_BUNDLE_STATE", "Bundle rỗng không kích hoạt được.")
    current = (RuleBundle.objects.select_for_update().filter(
        capability=bundle.capability, status=RuleBundle.Status.ACTIVE).first())
    if current is not None:
        current.status = RuleBundle.Status.RETIRED
        current.save(update_fields=["status", "updated_at"])
        bundle.previous_bundle_id = current.id
    bundle.status = RuleBundle.Status.ACTIVE
    bundle.activated_by_subject = actor_subject
    bundle.activated_at = timezone.now()
    bundle.save(update_fields=["status", "previous_bundle_id",
                               "activated_by_subject", "activated_at",
                               "updated_at"])
    record_audit("rule.bundle_activated", actor_subject=actor_subject,
                 resource_type="rule_bundle", resource_id=bundle.id,
                 detail={"capability": bundle.capability,
                         "version": bundle.version})
    return bundle


@transaction.atomic
def rollback_bundle(actor_subject: str, bundle_id) -> RuleBundle:
    """Rollback bundle ACTIVE về bundle liền trước, nguyên tử, giữ lịch sử."""
    bundle = RuleBundle.objects.select_for_update().filter(
        id=bundle_id, status=RuleBundle.Status.ACTIVE).first()
    if bundle is None or not bundle.previous_bundle_id:
        raise conflict("INVALID_BUNDLE_STATE",
                       "Không có bundle trước để rollback.")
    previous = RuleBundle.objects.select_for_update().filter(
        id=bundle.previous_bundle_id).first()
    if previous is None:
        raise conflict("INVALID_BUNDLE_STATE",
                       "Bundle trước không còn tồn tại để rollback.")
    bundle.status = RuleBundle.Status.RETIRED
    bundle.save(update_fields=["status", "updated_at"])
    previous.status = RuleBundle.Status.ACTIVE
    previous.activated_by_subject = actor_subject
    previous.activated_at = timezone.now()
    previous.save(update_fields=["status", "activated_by_subject",
                                 "activated_at", "updated_at"])
    record_audit("rule.bundle_rolled_back", actor_subject=actor_subject,
                 resource_type="rule_bundle", resource_id=previous.id,
                 detail={"capability": previous.capability,
                         "version": previous.version})
    return previous


def build_and_activate_bundle(actor_subject: str, capability: str,
                              activator_subject: str = "") -> RuleBundle:
    """Tương thích nội bộ: build rồi activate bởi người khác người build."""
    bundle = build_bundle(actor_subject, capability)
    return activate_bundle(activator_subject or actor_subject, bundle.id)


def get_active_bundle(capability: str) -> RuleBundle:
    """Lấy bundle ACTIVE cho runtime (MCS-04); không có thì 404, không trả DRAFT."""
    bundle = (RuleBundle.objects.filter(capability=capability,
                                        status=RuleBundle.Status.ACTIVE)
              .order_by("-version").first())
    if bundle is None:
        raise MachineServiceError("ACTIVE_BUNDLE_NOT_FOUND",
                                  "Chưa có bundle quy tắc đang hoạt động.",
                                  http_status=404)
    return bundle
