"""Model kỹ thuật dùng chung: định danh UUID, thời gian, khóa idempotency.

Common chỉ chứa logic kỹ thuật, không chứa nghiệp vụ của module nào và
không import internal của module nghiệp vụ (tránh dependency ngược).
"""
import uuid

from django.db import models


class UuidModel(models.Model):
    """Khóa chính UUID để tham chiếu chéo module không lộ khóa tuần tự."""

    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    created_at = models.DateTimeField(auto_now_add=True)
    updated_at = models.DateTimeField(auto_now=True)

    class Meta:
        abstract = True


class IdempotencyRecord(UuidModel):
    """Ghi nhận Idempotency-Key theo actor + endpoint (Contract v1 mục 1).

    Cùng key + cùng payload trả lại kết quả cũ; cùng key khác payload là
    xung đột 409. Thời hạn lưu key là BLOCKED_DECISION (đặc tả chưa chốt TTL).
    """

    actor_subject = models.CharField(max_length=256, db_index=True)
    endpoint = models.CharField(max_length=256)
    idempotency_key = models.CharField(max_length=256)
    payload_hash = models.CharField(max_length=64)
    resource_id = models.CharField(max_length=256, blank=True)
    response_status = models.PositiveIntegerField(default=0)

    class Meta:
        constraints = [models.UniqueConstraint(
            fields=["actor_subject", "endpoint", "idempotency_key"],
            name="uniq_idempotency_actor_endpoint_key")]
