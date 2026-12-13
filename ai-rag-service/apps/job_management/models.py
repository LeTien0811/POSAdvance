"""Schema job_management: job nền, attempt, retry, DLQ (MCS-20–22, 30, 45, 48).

Module này theo dõi vòng đời job, không biết nội dung nghiệp vụ của job.
Đơn vị claim GPU/stage vẫn thuộc ai_orchestration/inference_runtime; quan hệ
job <-> AI stage là BLOCKED_DECISION, ở đây liên kết qua owner_module +
resource_id để không khóa cứng ownership khi chưa chốt.
"""
from django.db import models

from apps.common.models import UuidModel


class WorkerJob(UuidModel):
    """Một job nền do module sở hữu tạo, job_management theo dõi trạng thái."""

    class JobType(models.TextChoices):
        AI_CPU = "AI_CPU"
        AI_GPU = "AI_GPU"
        EMBED = "EMBED"
        INDEX = "INDEX"
        QUANT = "QUANT"
        EVAL = "EVAL"
        TRAIN = "TRAIN"
        CLEANUP = "CLEANUP"
        DOCUMENT = "DOCUMENT"

    class Status(models.TextChoices):
        QUEUED = "QUEUED"
        RUNNING = "RUNNING"
        RETRY_SCHEDULED = "RETRY_SCHEDULED"
        SUCCEEDED = "SUCCEEDED"
        FAILED = "FAILED"
        CANCEL_REQUESTED = "CANCEL_REQUESTED"
        CANCELLED = "CANCELLED"
        DEAD_LETTER = "DEAD_LETTER"

    job_type = models.CharField(max_length=32, choices=JobType.choices, db_index=True)
    owner_module = models.CharField(max_length=64, db_index=True)
    resource_id = models.CharField(max_length=256, db_index=True)
    group_id = models.CharField(max_length=128, blank=True)
    # NULL giữ provenance chưa biết của dòng legacy.
    store_id = models.CharField(max_length=128, blank=True, null=True)
    merchant_id = models.CharField(max_length=128, blank=True, db_index=True)
    status = models.CharField(max_length=32, choices=Status.choices,
                              default=Status.QUEUED, db_index=True)
    priority = models.IntegerField(default=0)
    attempt_no = models.PositiveIntegerField(default=0)
    max_attempts = models.PositiveIntegerField(default=3)
    progress_percent = models.PositiveIntegerField(default=0)
    idempotency_key = models.CharField(max_length=256, blank=True)
    correlation_id = models.CharField(max_length=64, blank=True, db_index=True)
    error_code = models.CharField(max_length=128, blank=True)
    # Actor gốc để revalidate quyền tại claim/execute (DEC-15); job hệ thống
    # không gắn merchant thì để trống, job merchant thiếu actor bị fail-closed.
    requested_by_subject = models.CharField(max_length=256, blank=True)
    # Lease worker local + fencing token đơn điệu (DEC-16): completion của
    # token cũ bị từ chối, lease hết hạn thì job được cấp lại cho worker khác.
    leased_by_worker = models.CharField(max_length=256, blank=True, db_index=True)
    lease_expires_at = models.DateTimeField(null=True, blank=True)
    fencing_token = models.PositiveBigIntegerField(default=0)
    heartbeat_at = models.DateTimeField(null=True, blank=True)
    result_ref = models.CharField(max_length=512, blank=True)
    result_hash = models.CharField(max_length=64, blank=True)
    version = models.PositiveIntegerField(default=1)

    class Meta:
        constraints = [models.UniqueConstraint(
            fields=["owner_module", "idempotency_key"],
            condition=models.Q(idempotency_key__gt=""),
            name="uniq_job_owner_idempotency")]


class JobAttempt(UuidModel):
    """Một lần chạy job; ghi failure idempotent theo job + attempt (MCS-22)."""

    job = models.ForeignKey(WorkerJob, on_delete=models.CASCADE, related_name="attempts")
    attempt_no = models.PositiveIntegerField()
    status = models.CharField(max_length=32)
    worker_id = models.CharField(max_length=128, blank=True)
    fencing_token = models.PositiveBigIntegerField(default=0)
    error_code = models.CharField(max_length=128, blank=True)
    retryable = models.BooleanField(default=False)
    checkpoint_ref = models.CharField(max_length=512, blank=True)
    next_retry_at = models.DateTimeField(null=True, blank=True)
    started_at = models.DateTimeField(null=True, blank=True)
    finished_at = models.DateTimeField(null=True, blank=True)

    class Meta:
        constraints = [models.UniqueConstraint(
            fields=["job", "attempt_no"], name="uniq_job_attempt_no")]


class JobRetrySchedule(UuidModel):
    """Lịch retry do DB scheduler phát lại qua outbox khi đến hạn (MCS-45)."""

    job = models.ForeignKey(WorkerJob, on_delete=models.CASCADE,
                            related_name="retry_schedules")
    retry_at = models.DateTimeField(db_index=True)
    reason = models.CharField(max_length=256, blank=True)
    dispatched_at = models.DateTimeField(null=True, blank=True)


class JobDeadLetter(UuidModel):
    """Poison event / job hết retry: giữ trace để operator replay có duyệt."""

    job = models.ForeignKey(WorkerJob, on_delete=models.CASCADE,
                            related_name="dead_letters", null=True, blank=True)
    event_id = models.CharField(max_length=256, blank=True, db_index=True)
    topic = models.CharField(max_length=256, blank=True)
    error_code = models.CharField(max_length=128)
    payload_ref = models.CharField(max_length=512, blank=True)
    replayed_at = models.DateTimeField(null=True, blank=True)
    replayed_by_subject = models.CharField(max_length=256, blank=True)


class JobDependency(UuidModel):
    """Phụ thuộc job-job; chỉ tạo khi thật cần DAG (đặc tả để ngỏ)."""

    job = models.ForeignKey(WorkerJob, on_delete=models.CASCADE,
                            related_name="dependencies")
    depends_on = models.ForeignKey(WorkerJob, on_delete=models.CASCADE,
                                   related_name="dependents")


class JobCheckpoint(UuidModel):
    """Checkpoint bền vững theo stage của job (DEC-16, MCS-41/45).

    Chỉ worker giữ fencing token hiện tại mới ghi được; checkpoint không
    chứa prompt/answer/token, chỉ tham chiếu + hash + tiến độ.
    """

    job = models.ForeignKey(WorkerJob, on_delete=models.CASCADE,
                            related_name="checkpoints")
    stage = models.CharField(max_length=64)
    fencing_token = models.PositiveBigIntegerField(default=0)
    checkpoint = models.JSONField(default=dict)
    version = models.PositiveIntegerField(default=1)

    class Meta:
        constraints = [models.UniqueConstraint(
            fields=["job", "stage"], name="uniq_job_checkpoint_stage")]
