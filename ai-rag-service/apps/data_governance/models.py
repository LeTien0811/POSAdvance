"""Schema data_governance: chính sách dữ liệu, legal hold, audit (MCS-34).

Module này quy định retention/masking/legal hold và giữ audit append-only;
nó không trực tiếp sửa/xóa dữ liệu của module khác. Module sở hữu dữ liệu
tự thực thi purge sau khi hỏi legal hold tại đây.
"""
from django.db import models

from apps.common.models import UuidModel


class DataPolicy(UuidModel):
    """Chính sách dữ liệu theo khóa + phạm vi; nội dung nằm ở revision."""

    policy_key = models.CharField(max_length=128)
    scope_type = models.CharField(max_length=32, default="SYSTEM")
    scope_ref = models.CharField(max_length=128, blank=True)

    class Meta:
        constraints = [models.UniqueConstraint(
            fields=["policy_key", "scope_type", "scope_ref"],
            name="uniq_data_policy_key_scope")]


class DataPolicyRevision(UuidModel):
    """Revision chính sách: đổi chính sách tạo revision mới, không ghi đè."""

    class Status(models.TextChoices):
        # APPROVE != ACTIVATE (DEC-18/24): APPROVED chưa áp dụng purge.
        DRAFT = "DRAFT"
        APPROVED = "APPROVED"
        ACTIVE = "ACTIVE"
        RETIRED = "RETIRED"
        REJECTED = "REJECTED"

    policy = models.ForeignKey(DataPolicy, on_delete=models.PROTECT,
                               related_name="revisions")
    revision_no = models.PositiveIntegerField()
    retention_days = models.PositiveIntegerField(null=True, blank=True)
    masking_rules = models.JSONField(default=dict)
    effective_from = models.DateTimeField(null=True, blank=True)
    status = models.CharField(max_length=16, choices=Status.choices,
                              default=Status.DRAFT, db_index=True)
    created_by_subject = models.CharField(max_length=256)
    approved_by_subject = models.CharField(max_length=256, blank=True)
    activated_by_subject = models.CharField(max_length=256, blank=True)
    reason = models.TextField(blank=True)

    class Meta:
        constraints = [
            models.UniqueConstraint(
                fields=["policy", "revision_no"],
                name="uniq_policy_revision_no"),
            models.UniqueConstraint(
                fields=["policy"], condition=models.Q(status="ACTIVE"),
                name="uniq_active_policy_revision"),
        ]


class LegalHold(UuidModel):
    """Legal hold chặn purge tài nguyên đang bị giữ vì lý do pháp lý."""

    class Status(models.TextChoices):
        ACTIVE = "ACTIVE"
        RELEASED = "RELEASED"

    resource_type = models.CharField(max_length=128, db_index=True)
    resource_id = models.CharField(max_length=256, db_index=True)
    status = models.CharField(max_length=16, choices=Status.choices,
                              default=Status.ACTIVE)
    reason = models.TextField()
    placed_by_subject = models.CharField(max_length=256)
    released_by_subject = models.CharField(max_length=256, blank=True)


class AuditEvent(UuidModel):
    """Audit append-only: chỉ id/mã/count, không prompt/token/PII/secret."""

    action = models.CharField(max_length=128, db_index=True)
    actor_subject = models.CharField(max_length=256, blank=True)
    group_id = models.CharField(max_length=128, blank=True)
    merchant_id = models.CharField(max_length=128, blank=True)
    store_id = models.CharField(max_length=128, blank=True)
    resource_type = models.CharField(max_length=128, blank=True)
    resource_id = models.CharField(max_length=256, blank=True)
    trace_id = models.CharField(max_length=64, blank=True, db_index=True)
    detail = models.JSONField(default=dict)

    class Meta:
        ordering = ["-created_at"]


class RetentionExecution(UuidModel):
    """Một lần thực thi retention của module sở hữu (dry-run hoặc thật)."""

    policy_revision = models.ForeignKey(DataPolicyRevision, on_delete=models.PROTECT,
                                        related_name="executions")
    owner_module = models.CharField(max_length=64)
    dry_run = models.BooleanField(default=True)
    processed = models.PositiveIntegerField(default=0)
    purged = models.PositiveIntegerField(default=0)
    skipped_hold = models.PositiveIntegerField(default=0)
    status = models.CharField(max_length=32, default="COMPLETED")


class DataAccessRequest(UuidModel):
    """Yêu cầu truy cập/xuất/xóa dữ liệu (phần mở rộng MCS-34, chờ quyết định)."""

    class Kind(models.TextChoices):
        ACCESS = "ACCESS"
        EXPORT = "EXPORT"
        DELETE = "DELETE"

    kind = models.CharField(max_length=16, choices=Kind.choices)
    requester_subject = models.CharField(max_length=256)
    merchant_id = models.CharField(max_length=128, blank=True)
    status = models.CharField(max_length=32, default="PENDING")
