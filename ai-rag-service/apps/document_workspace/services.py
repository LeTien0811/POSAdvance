"""Dịch vụ document_workspace: lưu/sửa/xóa tài liệu, khung thuế, purge.

File thật nằm ở object storage ngoài DB; ứng viên chỉ giữ storage_ref +
checksum sau khi upload đã xác thực/scan ở tầng trên (upload/scan contract
là BLOCKED_DECISION). Owner/merchant luôn từ ngữ cảnh đã xác minh.
"""
from __future__ import annotations

import hashlib

from django.db import transaction
from django.utils import timezone

from apps.common.idempotency import create_scoped_resource
from apps.common.authorization import VerifiedContext, owned_scope_filters, scope_allows
from apps.common.errors import MachineServiceError, conflict, not_found
from apps.data_governance.services import has_active_legal_hold, record_audit
from apps.job_management.models import WorkerJob
from apps.job_management.services import create_job

from .models import (DocumentPurgeRun, DocumentRecord, DocumentRevision,
                     TaxDraft)


def document_visible(context: VerifiedContext, document) -> bool:
    """Kiểm phạm vi thuần (test được): owner + scope_allows, không lộ tenant.

    System actor không mặc nhiên đọc tài liệu riêng của merchant; chỉ owner
    trong đúng group/merchant/store đã xác minh mới thấy (DEC-15/18).
    """
    if document is None or document.status == DocumentRecord.Status.PURGED:
        return False
    if document.owner_subject != context.subject:
        return False
    return scope_allows(context, document.group_id or None,
                        document.merchant_id or None,
                        document.store_id or None) or not (
        document.group_id or document.merchant_id or document.store_id)


def _owned_document(context: VerifiedContext, document_id) -> DocumentRecord:
    """Tài liệu của tenant khác trả 404 để không lộ sự tồn tại."""
    document = DocumentRecord.objects.filter(id=document_id).first()
    if not document_visible(context, document):
        raise not_found("Không tìm thấy tài liệu.")
    return document


def document_scope_filters(context: VerifiedContext) -> dict:
    return owned_scope_filters(context)


@transaction.atomic
def create_document(context: VerifiedContext, title: str, document_type: str,
                    storage_ref: str, raw: bytes, mime_type: str,
                    idempotency_key: str) -> DocumentRecord:
    """Lưu tài liệu revision 1 (MCS-13); trùng idempotency key trả bản cũ."""
    digest = hashlib.sha256(raw).hexdigest()
    payload = {"title": title, "documentType": document_type,
               "storageRef": storage_ref, "sha256": digest, "mimeType": mime_type}
    document, created = create_scoped_resource(
        DocumentRecord, context, idempotency_key, payload,
        title=title, document_type=document_type)
    if not created:
        if not document_visible(context, document):
            raise not_found("Không tìm thấy tài liệu.")
        return document
    DocumentRevision.objects.create(
        document=document, revision_no=1, storage_ref=storage_ref,
        sha256=digest, mime_type=mime_type,
        size_bytes=len(raw), created_by_subject=context.subject)
    record_audit("document.created", actor_subject=context.subject,
                 merchant_id=document.merchant_id, resource_type="document",
                 resource_id=document.id)
    return document


@transaction.atomic
def create_document_revision(context: VerifiedContext, document_id,
                             expected_revision_no: int, storage_ref: str,
                             raw: bytes, mime_type: str,
                             reason: str) -> DocumentRevision:
    """Tạo revision mới (MCS-14): không overwrite bản cũ/đang sử dụng,
    đổi tenant/owner bị từ chối vì phạm vi lấy từ ngữ cảnh đã xác minh."""
    document = _owned_document(context, document_id)
    if document.status == DocumentRecord.Status.DELETED:
        raise conflict("INVALID_STATE", "Tài liệu đã xóa, không tạo revision.")
    latest = document.revisions.order_by("-revision_no").first()
    latest_no = latest.revision_no if latest else 0
    if latest_no != expected_revision_no:
        raise conflict("STALE_DOCUMENT_REVISION",
                       "Revision tài liệu đã thay đổi, vui lòng tải lại.")
    revision = DocumentRevision.objects.create(
        document=document, revision_no=latest_no + 1, storage_ref=storage_ref,
        sha256=hashlib.sha256(raw).hexdigest(), mime_type=mime_type,
        size_bytes=len(raw), created_by_subject=context.subject)
    record_audit("document.revision_created", actor_subject=context.subject,
                 merchant_id=document.merchant_id, resource_type="document",
                 resource_id=document.id,
                 detail={"revisionNo": revision.revision_no,
                         "reason": reason[:200]})
    return revision


@transaction.atomic
def request_document_deletion(context: VerifiedContext, document_id,
                              reason: str) -> DocumentRecord:
    """Xóa logic trước (MCS-15): chặn tải ngay, purge vật lý khi hết retention
    và không còn legal hold."""
    document = _owned_document(context, document_id)
    if has_active_legal_hold("document", document.id):
        raise conflict("LEGAL_HOLD_ACTIVE",
                       "Tài liệu đang bị legal hold, không xóa được.")
    document.status = DocumentRecord.Status.DELETED
    document.save(update_fields=["status", "updated_at"])
    record_audit("document.deleted", actor_subject=context.subject,
                 merchant_id=document.merchant_id, resource_type="document",
                 resource_id=document.id, detail={"reason": reason[:200]})
    return document


TAX_CALCULATION_METHODS = ("DIRECT", "CREDIT", "PRESUMPTIVE")


@transaction.atomic
def create_tax_draft(context: VerifiedContext, tax_period: str,
                     taxpayer_type: str, template_key: str,
                     source_refs: list, subject_ref: str = "",
                     calculation_method: str = "",
                     template_version: str = "") -> TaxDraft:
    """Tạo khung khai báo thuế nháp (MCS-25): chỉ bản nháp + missingFields,
    không tự tính sổ/nộp tờ khai; số liệu lấy qua API nghiệp vụ có kiểm quyền
    ở bước worker, không embedding toàn bộ giao dịch."""
    if not context.merchant_id:
        raise MachineServiceError("MERCHANT_SCOPE_DENIED",
                                  "Khung thuế nháp cần phạm vi merchant.",
                                  http_status=403)
    # Phương pháp tính chưa rõ thì ghi missingFields + NEEDS_REVIEW, không
    # tự suy diễn quy định thuế hay bịa citation (DEC-20).
    missing = []
    if calculation_method and calculation_method not in TAX_CALCULATION_METHODS:
        raise MachineServiceError("INVALID_TAX_METHOD",
                                  "calculationMethod không thuộc enum chuẩn.")
    if not calculation_method:
        missing.append("calculationMethod")
    if not subject_ref:
        missing.append("subjectRef")
    if not source_refs:
        missing.append("sourceRefs")
    draft = TaxDraft.objects.create(
        merchant_id=context.merchant_id, owner_subject=context.subject,
        group_id=context.group_id or "", store_id=context.store_id or "",
        tax_period=tax_period, taxpayer_type=taxpayer_type,
        template_key=template_key, source_refs=source_refs or [],
        subject_ref=subject_ref or "",
        calculation_method=calculation_method or "",
        template_version=template_version or "",
        missing_fields=missing,
        review_state=(TaxDraft.ReviewState.NEEDS_REVIEW if missing
                      else TaxDraft.ReviewState.QUEUED))
    job = create_job("document_workspace", WorkerJob.JobType.DOCUMENT, draft.id,
                     merchant_id=context.merchant_id, group_id=context.group_id or "",
                     requested_by_subject=context.subject, correlation_id=str(draft.id),
                     store_id=context.store_id or "")
    draft.job_id = job.id
    draft.save(update_fields=["job_id", "updated_at"])
    record_audit("tax_draft.created", actor_subject=context.subject,
                 merchant_id=context.merchant_id, resource_type="tax_draft",
                 resource_id=draft.id)
    return draft


@transaction.atomic
def run_document_purge(actor_subject: str, policy_id, dry_run: bool,
                       batch_size: int = 100) -> DocumentPurgeRun:
    """Dọn tài liệu hết retention (MCS-16): dry-run không xóa, legal hold
    tuyệt đối không purge, job trùng chạy lại vẫn idempotent theo trạng thái."""
    now = timezone.now()
    candidates = list(DocumentRecord.objects.filter(
        status=DocumentRecord.Status.DELETED,
        retention_until__isnull=False, retention_until__lte=now)[:batch_size])
    purged = skipped_hold = 0
    for document in candidates:
        if has_active_legal_hold("document", document.id):
            skipped_hold += 1
            continue
        if not dry_run:
            document.status = DocumentRecord.Status.PURGED
            document.save(update_fields=["status", "updated_at"])
        purged += 1
    run = DocumentPurgeRun.objects.create(
        policy_id=policy_id or None, dry_run=dry_run,
        processed=len(candidates), purged=purged, skipped_hold=skipped_hold)
    record_audit("document.purge_run", actor_subject=actor_subject,
                 resource_type="document_purge_run", resource_id=run.id,
                 detail={"dryRun": dry_run, "purged": purged,
                         "skippedHold": skipped_hold})
    return run

# --- v1.1 GET list/detail/filter/pagination + download (DEC-18, BUG-007) ---
import base64 as _base64


def _page(queryset, cursor: str, limit: int):
    """Phân trang cursor mờ (offset đã mã hóa) trên thứ tự ổn định."""
    try:
        offset = int(_base64.urlsafe_b64decode(cursor.encode()).decode()) if cursor else 0
        if offset < 0:
            raise ValueError
    except Exception:
        raise MachineServiceError("INVALID_CURSOR", "cursor không hợp lệ.")
    rows = list(queryset[offset:offset + limit + 1])
    next_cursor = (_base64.urlsafe_b64encode(str(offset + limit).encode()).decode()
                   if len(rows) > limit else None)
    return rows[:limit], next_cursor


def _check_enum(value, allowed, field):
    """Filter ngoài enum canonical bị từ chối, không âm thầm bỏ qua."""
    if value and value not in allowed:
        raise MachineServiceError("INVALID_FILTER", f"{field} không hợp lệ.")
    return value


def list_documents(context, status_filter="", document_type="", cursor="",
                   limit=20):
    """Danh sách tài liệu trong phạm vi; đọc được cả khi model offline."""
    _check_enum(status_filter, DocumentRecord.Status.values, "status")
    _check_enum(document_type, DocumentRecord.DocumentType.values, "documentType")
    qs = (DocumentRecord.objects.filter(**document_scope_filters(context))
          .exclude(status=DocumentRecord.Status.PURGED)
          .order_by("-created_at", "-id"))
    if status_filter:
        qs = qs.filter(status=status_filter)
    if document_type:
        qs = qs.filter(document_type=document_type)
    rows, next_cursor = _page(qs, cursor, limit)
    return [d for d in rows if document_visible(context, d)], next_cursor


def get_document(context, document_id):
    """Chi tiết tài liệu; tenant khác nhận 404."""
    return _owned_document(context, document_id)


def list_document_revisions(context, document_id, cursor="", limit=20):
    """Revision của tài liệu trong phạm vi, mới nhất trước."""
    document = _owned_document(context, document_id)
    return _page(document.revisions.order_by("-revision_no"), cursor, limit)


def get_document_revision(context, document_id, revision_no):
    """Chi tiết một revision; không lộ storage_ref nội bộ ra payload."""
    document = _owned_document(context, document_id)
    revision = document.revisions.filter(revision_no=revision_no).first()
    if revision is None:
        raise not_found("Không tìm thấy revision.")
    return revision


def _scoped_tax_drafts(context):
    """Store chỉ thấy bản nháp có provenance khớp, kể cả trước phân trang."""
    from django.db.models import Q

    qs = TaxDraft.objects.filter(owner_subject=context.subject, merchant_id=context.merchant_id)
    qs = qs.filter(Q(group_id__in=["", context.group_id or ""]) | Q(group_id__isnull=True))
    if context.store_id:
        qs = qs.filter(store_id=context.store_id)
    return qs


def list_tax_drafts(context, review_state="", tax_period="", cursor="",
                    limit=20):
    """Danh sách khung thuế nháp trong phạm vi merchant/owner."""
    _check_enum(review_state, TaxDraft.ReviewState.values, "status")
    qs = _scoped_tax_drafts(context).order_by("-created_at", "-id")
    if review_state:
        qs = qs.filter(review_state=review_state)
    if tax_period:
        qs = qs.filter(tax_period=tax_period)
    return _page(qs, cursor, limit)


def get_tax_draft(context, tax_draft_id):
    """Chi tiết khung thuế nháp; khác tenant trả 404."""
    draft = _scoped_tax_drafts(context).filter(id=tax_draft_id).first()
    if draft is None:
        raise not_found("Không tìm thấy khung thuế nháp.")
    return draft


def authorize_document_download(context, document_id, revision_no=None):
    """Cấp quyền tải sau revalidate ở view (DEC-18/16.1).

    Kiểm lại scope tại thời điểm tải, trạng thái xóa/retention và legal
    hold. Legal hold chặn purge/xóa chứ không chặn owner đọc bản lưu giữ;
    mọi lần tải đều audit. Hàm chỉ trả revision đã được phép — việc ký URL
    thuộc object-storage adapter chưa có contract nên view fail-closed 503,
    không bịa signed URL và không lộ storage_ref/tenant.
    """
    document = _owned_document(context, document_id)
    if document.status in (DocumentRecord.Status.DELETED,
                           DocumentRecord.Status.PURGE_PENDING):
        raise not_found("Không tìm thấy tài liệu.")
    if document.retention_until and document.retention_until <= timezone.now():
        raise MachineServiceError(
            "RETENTION_EXPIRED", "Tài liệu đã hết thời hạn lưu giữ.",
            http_status=410)
    revision = (document.revisions.filter(revision_no=revision_no).first()
                if revision_no else
                document.revisions.order_by("-revision_no").first())
    if revision is None:
        raise not_found("Không tìm thấy revision.")
    record_audit("document.download_authorized", actor_subject=context.subject,
                 merchant_id=document.merchant_id, resource_type="document",
                 resource_id=document.id,
                 detail={"revisionNo": revision.revision_no,
                         "legalHold": has_active_legal_hold(
                             "document", document.id)})
    return document, revision
