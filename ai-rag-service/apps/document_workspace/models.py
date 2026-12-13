"""Schema document_workspace: tài liệu thành viên, revision, khung thuế nháp,
purge (MCS-13–16, 25). Không ghi sổ kế toán, không tự nộp tờ khai; tài liệu
AI sinh là bản nháp chờ người dùng kiểm tra.
"""
from django.db import models

from apps.common.models import UuidModel


class DocumentRecord(UuidModel):
    """Tài liệu thuộc một merchant/owner; revision bất biến nằm ở bảng con."""

    class DocumentType(models.TextChoices):
        TAX_DRAFT = "TAX_DRAFT"
        LETTER = "LETTER"
        TEMPLATE = "TEMPLATE"
        UPLOAD = "UPLOAD"

    class Status(models.TextChoices):
        ACTIVE = "ACTIVE"
        DELETED = "DELETED"
        PURGE_PENDING = "PURGE_PENDING"
        PURGED = "PURGED"

    group_id = models.CharField(max_length=128, blank=True)
    merchant_id = models.CharField(max_length=128, blank=True, db_index=True)
    store_id = models.CharField(max_length=128, blank=True)
    owner_subject = models.CharField(max_length=256, db_index=True)
    title = models.CharField(max_length=512)
    document_type = models.CharField(max_length=32, choices=DocumentType.choices,
                                     default=DocumentType.UPLOAD)
    status = models.CharField(max_length=16, choices=Status.choices,
                              default=Status.ACTIVE)
    retention_until = models.DateTimeField(null=True, blank=True)
    idempotency_key = models.CharField(max_length=256, blank=True)
    payload_hash = models.CharField(max_length=64, blank=True)

    class Meta:
        constraints = [models.UniqueConstraint(
            fields=["owner_subject", "group_id", "merchant_id", "store_id",
                    "idempotency_key"],
            condition=models.Q(idempotency_key__gt=""),
            name="uniq_document_owner_idempotency")]


class DocumentRevision(UuidModel):
    """Một revision file bất biến: storage ref + checksum + nguồn AI request."""

    document = models.ForeignKey(DocumentRecord, on_delete=models.CASCADE,
                                 related_name="revisions")
    revision_no = models.PositiveIntegerField()
    storage_ref = models.CharField(max_length=1024)
    sha256 = models.CharField(max_length=64)
    mime_type = models.CharField(max_length=128)
    size_bytes = models.PositiveBigIntegerField(default=0)
    source_ai_request_id = models.UUIDField(null=True, blank=True)
    template_version = models.CharField(max_length=64, blank=True)
    source_citation_ids = models.JSONField(default=list)
    created_by_subject = models.CharField(max_length=256)

    class Meta:
        constraints = [models.UniqueConstraint(
            fields=["document", "revision_no"], name="uniq_document_revision_no")]


class TaxDraft(UuidModel):
    """Khung khai báo thuế nháp (MCS-25): không có trạng thái SUBMITTED."""

    class ReviewState(models.TextChoices):
        QUEUED = "QUEUED"
        DRAFT_READY = "DRAFT_READY"
        NEEDS_REVIEW = "NEEDS_REVIEW"
        FAILED = "FAILED"

    group_id = models.CharField(max_length=128, blank=True, null=True)
    store_id = models.CharField(max_length=128, blank=True, null=True)
    merchant_id = models.CharField(max_length=128, db_index=True)
    owner_subject = models.CharField(max_length=256)
    tax_period = models.CharField(max_length=32)
    taxpayer_type = models.CharField(max_length=64)
    template_key = models.CharField(max_length=128)
    # DEC-20: khung thuế nháp ghi rõ chủ thể/kỳ/phương pháp/nguồn; không bịa
    # trích dẫn pháp lý — citation chỉ có khi nguồn đã duyệt cung cấp.
    subject_ref = models.CharField(max_length=256, blank=True)
    calculation_method = models.CharField(max_length=32, blank=True)
    template_version = models.CharField(max_length=64, blank=True)
    source_refs = models.JSONField(default=list)
    missing_fields = models.JSONField(default=list)
    review_state = models.CharField(max_length=16, choices=ReviewState.choices,
                                    default=ReviewState.QUEUED)
    document = models.ForeignKey(DocumentRecord, on_delete=models.PROTECT,
                                 related_name="tax_drafts",
                                 null=True, blank=True)
    job_id = models.UUIDField(null=True, blank=True)


class DocumentPurgeRun(UuidModel):
    """Một lần dọn tài liệu hết hạn (MCS-16); số ngày retention lấy từ policy,
    không hardcode "... days" chưa được Owner chốt."""

    policy_id = models.UUIDField(null=True, blank=True)
    dry_run = models.BooleanField(default=True)
    status = models.CharField(max_length=16, default="COMPLETED")
    processed = models.PositiveIntegerField(default=0)
    purged = models.PositiveIntegerField(default=0)
    skipped_hold = models.PositiveIntegerField(default=0)
