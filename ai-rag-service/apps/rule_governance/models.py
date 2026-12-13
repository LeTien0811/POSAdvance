"""Schema rule_governance: quy tắc AI, revision, duyệt, bundle (MCS-01–04).

Revision đã duyệt là bất biến; sửa nội dung tạo revision DRAFT mới, bản
ACTIVE cũ tiếp tục phục vụ runtime cho tới khi bundle mới được kích hoạt.
"""
from django.db import models

from apps.common.models import UuidModel


class RuleDefinition(UuidModel):
    """Định danh quy tắc theo ruleKey + scope; nội dung nằm ở revision."""

    rule_key = models.CharField(max_length=128)
    rule_type = models.CharField(max_length=64)
    scope = models.CharField(max_length=32, default="SYSTEM")
    name = models.CharField(max_length=256)

    class Meta:
        constraints = [models.UniqueConstraint(
            fields=["rule_key", "scope"], name="uniq_rule_key_scope")]


class RuleRevision(UuidModel):
    """Một phiên bản nội dung quy tắc; chỉ APPROVED mới vào bundle runtime."""

    class Status(models.TextChoices):
        DRAFT = "DRAFT"
        PENDING_APPROVAL = "PENDING_APPROVAL"
        APPROVED = "APPROVED"
        REJECTED = "REJECTED"

    definition = models.ForeignKey(RuleDefinition, on_delete=models.PROTECT,
                                   related_name="revisions")
    revision_no = models.PositiveIntegerField()
    content = models.JSONField(default=dict)
    priority = models.IntegerField(default=0)
    model_compatibility = models.JSONField(default=list)
    effective_from = models.DateTimeField(null=True, blank=True)
    status = models.CharField(max_length=32, choices=Status.choices,
                              default=Status.DRAFT, db_index=True)
    content_hash = models.CharField(max_length=64)
    created_by_subject = models.CharField(max_length=256)
    reason = models.TextField(blank=True)

    class Meta:
        constraints = [models.UniqueConstraint(
            fields=["definition", "revision_no"], name="uniq_rule_revision_no")]


class RuleReview(UuidModel):
    """Quyết định duyệt/từ chối một revision (MCS-03), lưu vết 4 mắt."""

    revision = models.ForeignKey(RuleRevision, on_delete=models.PROTECT,
                                 related_name="reviews")
    reviewer_subject = models.CharField(max_length=256)
    decision = models.CharField(max_length=16)  # APPROVE | REJECT
    comment = models.TextField(blank=True)


class RuleBundle(UuidModel):
    """Bộ quy tắc bất biến theo capability + version, có hash ổn định (MCS-04)."""

    class Status(models.TextChoices):
        DRAFT = "DRAFT"
        ACTIVE = "ACTIVE"
        RETIRED = "RETIRED"

    capability = models.CharField(max_length=64, db_index=True)
    version = models.PositiveIntegerField()
    content_hash = models.CharField(max_length=64)
    status = models.CharField(max_length=16, choices=Status.choices,
                              default=Status.DRAFT, db_index=True)
    # Người dựng bundle khác người kích hoạt (4 mắt, DEC-17); previous trỏ
    # bundle ACTIVE liền trước để rollback nguyên tử, giữ lịch sử bất biến.
    created_by_subject = models.CharField(max_length=256, blank=True)
    activated_by_subject = models.CharField(max_length=256, blank=True)
    previous_bundle_id = models.UUIDField(null=True, blank=True)
    activated_at = models.DateTimeField(null=True, blank=True)

    class Meta:
        constraints = [
            models.UniqueConstraint(
                fields=["capability", "version"],
                name="uniq_rule_bundle_version"),
            # DB chặn hai bundle ACTIVE cùng capability kể cả khi race.
            models.UniqueConstraint(
                fields=["capability"],
                condition=models.Q(status="ACTIVE"),
                name="uniq_active_rule_bundle_per_capability"),
        ]


class RuleBundleItem(UuidModel):
    """Một revision APPROVED trong bundle; bundle không chứa DRAFT/REJECTED."""

    bundle = models.ForeignKey(RuleBundle, on_delete=models.CASCADE,
                               related_name="items")
    revision = models.ForeignKey(RuleRevision, on_delete=models.PROTECT,
                                 related_name="bundle_items")

    class Meta:
        constraints = [models.UniqueConstraint(
            fields=["bundle", "revision"], name="uniq_bundle_item_revision")]
