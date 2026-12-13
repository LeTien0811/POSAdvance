"""Dịch vụ data_governance: audit, legal hold, vòng đời chính sách (MCS-34)."""
from __future__ import annotations

import logging

from django.db import transaction

from apps.common.context import current_trace_id
from apps.common.errors import MachineServiceError, conflict, not_found

from .models import AuditEvent, DataPolicy, DataPolicyRevision, LegalHold

logger = logging.getLogger(__name__)


def record_audit(action: str, actor_subject: str = "", group_id: str = "",
                 merchant_id: str = "", store_id: str = "",
                 resource_type: str = "", resource_id: str = "",
                 detail: dict | None = None) -> None:
    """Ghi audit append-only; detail chỉ chứa id/mã/count đã redacted.

    Lỗi ghi audit không được biến thành cấp quyền: đường từ chối vẫn ném lỗi
    sau khi gọi hàm này, còn lỗi audit được log phía server để vận hành xử lý.
    """
    try:
        AuditEvent.objects.create(
            action=action, actor_subject=actor_subject or "",
            group_id=group_id or "", merchant_id=merchant_id or "",
            store_id=store_id or "", resource_type=resource_type,
            resource_id=str(resource_id or ""), trace_id=current_trace_id(),
            detail=detail or {})
    except Exception:  # Không nuốt lỗi im lặng: log để cảnh báo vận hành.
        logger.exception("Không ghi được audit action=%s", action)


def has_active_legal_hold(resource_type: str, resource_id) -> bool:
    """Module sở hữu hỏi trước khi purge; hold ACTIVE thì tuyệt đối không xóa."""
    return LegalHold.objects.filter(
        resource_type=resource_type, resource_id=str(resource_id),
        status=LegalHold.Status.ACTIVE).exists()


@transaction.atomic
def create_policy_revision(actor_subject: str, policy_key: str, scope_type: str,
                           scope_ref: str, retention_days, masking_rules: dict,
                           reason: str) -> DataPolicyRevision:
    """Tạo revision DRAFT mới (MCS-34); chưa ACTIVE thì chưa áp dụng purge."""
    if retention_days is not None and retention_days < 0:
        raise MachineServiceError("RETENTION_POLICY_INVALID",
                                  "retentionDays không được âm.")
    if scope_type not in ("SYSTEM", "GROUP", "MERCHANT", "STORE"):
        raise MachineServiceError(
            "VALIDATION_ERROR",
            "scopeType phải là SYSTEM, GROUP, MERCHANT hoặc STORE.",
            http_status=400)
    if scope_type == "SYSTEM" and scope_ref:
        raise MachineServiceError(
            "VALIDATION_ERROR", "Policy SYSTEM không gắn scopeRef.",
            http_status=400)
    if scope_type != "SYSTEM" and not scope_ref:
        raise MachineServiceError(
            "VALIDATION_ERROR", "Policy theo tenant cần scopeRef.",
            http_status=400)
    policy, _ = DataPolicy.objects.get_or_create(
        policy_key=policy_key, scope_type=scope_type, scope_ref=scope_ref or "")
    next_no = (policy.revisions.order_by("-revision_no")
               .values_list("revision_no", flat=True).first() or 0) + 1
    revision = DataPolicyRevision.objects.create(
        policy=policy, revision_no=next_no, retention_days=retention_days,
        masking_rules=masking_rules or {}, created_by_subject=actor_subject,
        reason=reason or "")
    record_audit("data_policy.revision_created", actor_subject=actor_subject,
                 resource_type="data_policy", resource_id=policy.id,
                 detail={"revisionNo": next_no})
    return revision


def _get_policy_revision(policy_id, revision_no: int) -> DataPolicyRevision:
    """Lấy revision chính sách có khóa hàng, 404 nếu không có."""
    revision = (DataPolicyRevision.objects.select_for_update()
                .select_related("policy")
                .filter(policy_id=policy_id, revision_no=revision_no).first())
    if revision is None:
        raise not_found("Không tìm thấy revision chính sách dữ liệu.")
    return revision


@transaction.atomic
def approve_policy_revision(actor_subject: str, policy_id,
                            revision_no: int) -> DataPolicyRevision:
    """Duyệt revision DRAFT -> APPROVED (MCS-34); chưa áp dụng purge.

    APPROVE != ACTIVATE (DEC-18/24); người tạo không tự duyệt.
    """
    revision = _get_policy_revision(policy_id, revision_no)
    if revision.status != DataPolicyRevision.Status.DRAFT:
        raise conflict("INVALID_REVIEW_STATE", "Chỉ revision DRAFT mới duyệt được.")
    if revision.created_by_subject == actor_subject:
        raise MachineServiceError(
            "FOUR_EYES_VIOLATION", "Người tạo không tự duyệt chính sách của mình.",
            http_status=403)
    revision.status = DataPolicyRevision.Status.APPROVED
    revision.approved_by_subject = actor_subject
    revision.save(update_fields=["status", "approved_by_subject", "updated_at"])
    record_audit("data_policy.revision_approved", actor_subject=actor_subject,
                 resource_type="data_policy", resource_id=policy_id,
                 detail={"revisionNo": revision_no})
    return revision


@transaction.atomic
def reject_policy_revision(actor_subject: str, policy_id,
                           revision_no: int) -> DataPolicyRevision:
    """Từ chối revision DRAFT -> REJECTED; người tạo không tự quyết định."""
    revision = _get_policy_revision(policy_id, revision_no)
    if revision.status != DataPolicyRevision.Status.DRAFT:
        raise conflict("INVALID_REVIEW_STATE",
                       "Chỉ revision DRAFT mới từ chối được.")
    if revision.created_by_subject == actor_subject:
        raise MachineServiceError(
            "FOUR_EYES_VIOLATION",
            "Người tạo không tự từ chối chính sách của mình.", http_status=403)
    revision.status = DataPolicyRevision.Status.REJECTED
    revision.approved_by_subject = actor_subject
    revision.save(update_fields=["status", "approved_by_subject", "updated_at"])
    record_audit("data_policy.revision_rejected", actor_subject=actor_subject,
                 resource_type="data_policy", resource_id=policy_id,
                 detail={"revisionNo": revision_no})
    return revision


@transaction.atomic
def activate_policy_revision(actor_subject: str, policy_id,
                             revision_no: int) -> DataPolicyRevision:
    """Kích hoạt revision APPROVED -> ACTIVE nguyên tử, retire bản ACTIVE cũ.

    Người kích hoạt khác người tạo; bản APPROVED chưa kích hoạt không áp
    dụng retention/masking cho module sở hữu dữ liệu.
    """
    revision = _get_policy_revision(policy_id, revision_no)
    if revision.status != DataPolicyRevision.Status.APPROVED:
        raise conflict("INVALID_REVIEW_STATE",
                       "Chỉ revision APPROVED mới kích hoạt được.")
    if revision.created_by_subject == actor_subject:
        raise MachineServiceError(
            "FOUR_EYES_VIOLATION",
            "Người tạo không tự kích hoạt chính sách của mình.",
            http_status=403)
    (DataPolicyRevision.objects.select_for_update()
     .filter(policy=revision.policy, status=DataPolicyRevision.Status.ACTIVE)
     .update(status=DataPolicyRevision.Status.RETIRED))
    revision.status = DataPolicyRevision.Status.ACTIVE
    revision.activated_by_subject = actor_subject
    revision.save(update_fields=["status", "activated_by_subject", "updated_at"])
    record_audit("data_policy.revision_activated", actor_subject=actor_subject,
                 resource_type="data_policy", resource_id=policy_id,
                 detail={"revisionNo": revision_no})
    return revision


def approve_and_activate_revision(actor_subject: str,
                                  revision: DataPolicyRevision) -> DataPolicyRevision:
    """Tương thích nội bộ cũ: approve rồi activate, vẫn tách hai transition."""
    approved = approve_policy_revision(
        actor_subject, revision.policy_id, revision.revision_no)
    return activate_policy_revision(
        actor_subject, approved.policy_id, approved.revision_no)
