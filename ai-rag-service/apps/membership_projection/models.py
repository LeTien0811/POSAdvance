"""Schema membership_projection: snapshot thành viên chỉ đọc (MCS-09–12, 31).

Projection phục vụ lookup/định tuyến/đối soát, TUYỆT ĐỐI không cấp quyền.
Quyền thật luôn do Gateway/Authorization xác minh hiện thời.
"""
from django.db import models

from apps.common.models import UuidModel


class MemberProjection(UuidModel):
    """Snapshot tối thiểu một membership từ nguồn Merchant/System."""

    class Source(models.TextChoices):
        MERCHANT = "MERCHANT"
        SYSTEM = "SYSTEM"

    class Status(models.TextChoices):
        ACTIVE = "ACTIVE"
        INACTIVE = "INACTIVE"
        REVOKED = "REVOKED"

    source = models.CharField(max_length=16, choices=Source.choices, db_index=True)
    membership_id = models.CharField(max_length=256, db_index=True)
    user_id = models.CharField(max_length=256, db_index=True)
    group_id = models.CharField(max_length=128, blank=True, db_index=True)
    merchant_id = models.CharField(max_length=128, blank=True, db_index=True)
    store_id = models.CharField(max_length=128, blank=True)
    role_refs = models.JSONField(default=list)
    status = models.CharField(max_length=16, choices=Status.choices,
                              default=Status.ACTIVE)
    source_version = models.BigIntegerField(default=0)
    synced_at = models.DateTimeField(auto_now=True)

    class Meta:
        constraints = [models.UniqueConstraint(
            fields=["source", "membership_id"], name="uniq_projection_source_member")]


class MembershipSyncCursor(UuidModel):
    """Watermark đồng bộ theo nguồn/topic để phát hiện mất sự kiện."""

    source = models.CharField(max_length=64, unique=True)
    last_event_id = models.CharField(max_length=256, blank=True)
    last_source_version = models.BigIntegerField(default=0)
    updated_at = models.DateTimeField(auto_now=True)


class MembershipReconciliation(UuidModel):
    """Một lần đối soát snapshot với nguồn (MCS-31)."""

    source = models.CharField(max_length=16)
    scope_id = models.CharField(max_length=256, blank=True)
    class Mode(models.TextChoices):
        DIFF_ONLY = "DIFF_ONLY"
        REPAIR = "REPAIR"

    class Status(models.TextChoices):
        QUEUED = "QUEUED"
        RUNNING = "RUNNING"
        COMPLETED = "COMPLETED"
        FAILED = "FAILED"

    mode = models.CharField(max_length=32, choices=Mode.choices,
                            default=Mode.DIFF_ONLY)
    status = models.CharField(max_length=32, choices=Status.choices,
                              default=Status.QUEUED, db_index=True)
    differences = models.PositiveIntegerField(default=0)
    requested_by_subject = models.CharField(max_length=256)
