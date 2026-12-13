"""Schema inference_runtime: profile, instance, GPU lease, execution, quota
(MCS-19, 42, 47). RTX 4050 6GB: mặc định 1 LLM + 1 generation in-flight,
không giả định nhiều model chạy đồng thời; tăng concurrency chờ benchmark.
"""
from django.db import models

from apps.common.models import UuidModel


class RuntimeProfile(UuidModel):
    """Cấu hình chạy model có version: backend, context, sampling, placement."""

    name = models.CharField(max_length=128, unique=True)
    backend = models.CharField(max_length=32, default="LLAMA_CPP")
    context_length = models.PositiveIntegerField(default=4096)
    gpu_layers = models.IntegerField(default=-1)
    cpu_threads = models.PositiveIntegerField(default=4)
    sampling = models.JSONField(default=dict)
    max_concurrent_generations = models.PositiveIntegerField(default=1)


class GpuDevice(UuidModel):
    """Thiết bị GPU và ngân sách VRAM khả dụng cho scheduler."""

    device_key = models.CharField(max_length=128, unique=True)
    total_vram_mb = models.PositiveIntegerField()
    reserved_vram_mb = models.PositiveIntegerField(default=0)
    status = models.CharField(max_length=16, default="READY")


class ModelInstance(UuidModel):
    """Một model đang load trên runtime; heartbeat cũ thì UNKNOWN, không giả READY."""

    artifact_id = models.UUIDField(db_index=True)
    profile = models.ForeignKey(RuntimeProfile, on_delete=models.PROTECT,
                                related_name="instances")
    gpu_device = models.ForeignKey(GpuDevice, on_delete=models.PROTECT,
                                   related_name="instances",
                                   null=True, blank=True)
    state = models.CharField(max_length=16, default="LOADING", db_index=True)
    peak_vram_mb = models.PositiveIntegerField(default=0)
    model_revision = models.CharField(max_length=256, blank=True)
    supported_tasks = models.JSONField(default=list)
    last_heartbeat_at = models.DateTimeField(null=True, blank=True)


class GpuLease(UuidModel):
    """Lease GPU có fencing token: worker hết lease không commit kết quả."""

    class Status(models.TextChoices):
        ACTIVE = "ACTIVE"
        RELEASED = "RELEASED"
        EXPIRED = "EXPIRED"

    gpu_device = models.ForeignKey(GpuDevice, on_delete=models.PROTECT,
                                   related_name="leases")
    job_id = models.UUIDField(db_index=True)
    request_id = models.UUIDField(null=True, blank=True, db_index=True)
    merchant_id = models.CharField(max_length=128, blank=True, db_index=True)
    worker_subject = models.CharField(max_length=256, blank=True, db_index=True)
    # Fencing epoch tăng mỗi lần cấp lại lease cho cùng job: completion của
    # epoch cũ bị từ chối dù token còn khớp bản ghi cũ.
    fencing_epoch = models.PositiveBigIntegerField(default=1)
    renewed_at = models.DateTimeField(null=True, blank=True)
    generation_token = models.CharField(max_length=64)
    status = models.CharField(max_length=16, choices=Status.choices,
                              default=Status.ACTIVE, db_index=True)
    expires_at = models.DateTimeField()


class InferenceExecution(UuidModel):
    """Một lần sinh câu trả lời: token/timing/VRAM, không lưu prompt/answer."""

    request_id = models.UUIDField(db_index=True)
    artifact_id = models.UUIDField()
    profile = models.ForeignKey(RuntimeProfile, on_delete=models.PROTECT,
                                related_name="executions")
    status = models.CharField(max_length=16, default="RUNNING")
    prompt_tokens = models.PositiveIntegerField(default=0)
    generated_tokens = models.PositiveIntegerField(default=0)
    ttft_ms = models.PositiveIntegerField(null=True, blank=True)
    latency_ms = models.PositiveIntegerField(null=True, blank=True)
    peak_vram_mb = models.PositiveIntegerField(default=0)
    error_code = models.CharField(max_length=128, blank=True)


class GpuQuota(UuidModel):
    """Hạn mức GPU theo tenant (MCS-47); bảng này đặc tả chưa có schema,
    ứng viên bổ sung tối thiểu và ghi BLOCKED_DECISION về giá trị mặc định."""

    merchant_id = models.CharField(max_length=128, unique=True)
    max_queued_jobs = models.PositiveIntegerField(default=5)
    max_active_generations = models.PositiveIntegerField(default=1)
    max_tokens_per_request = models.PositiveIntegerField(default=2048)
    version = models.PositiveIntegerField(default=1)


class WorkerNode(UuidModel):
    """Worker local (Fedora CPU/GPU) đăng ký với control plane EC2 (DEC-16).

    Cloud sở hữu bản ghi này; worker chỉ pull/claim/heartbeat/result qua
    HTTPS riêng tư bằng danh tính dịch vụ, không nghe cổng public, không
    chạm Kafka/DB. Metric thiếu để null (missing != 0).
    """

    class Kind(models.TextChoices):
        CPU = "CPU"
        GPU = "GPU"
        BOTH = "BOTH"

    worker_subject = models.CharField(max_length=256, unique=True)
    client_id = models.CharField(max_length=128, blank=True)
    kind = models.CharField(max_length=8, choices=Kind.choices,
                            default=Kind.BOTH)
    # Chiều 1: sức khỏe tiến trình; chiều 2: model đã load chưa.
    worker_health = models.CharField(max_length=16, default="UNKNOWN")
    model_readiness = models.CharField(max_length=16, default="UNKNOWN")
    model_revision = models.CharField(max_length=256, blank=True)
    supported_tasks = models.JSONField(default=list)
    # Chiều 3: capacity generation (MVP GPU 1 slot, MCS-42/47).
    capacity_total = models.PositiveIntegerField(default=0)
    capacity_in_use = models.PositiveIntegerField(default=0)
    # Chiều 4: lịch mong muốn có bằng chứng; thiếu bằng chứng không là SLEEPING.
    desired_state = models.CharField(max_length=16, default="RUNNING")
    desired_reason = models.CharField(max_length=256, blank=True)
    desired_by_subject = models.CharField(max_length=256, blank=True)
    desired_at = models.DateTimeField(null=True, blank=True)
    # Chiều 5: độ tươi heartbeat; seq đơn điệu chống heartbeat cũ ghi đè.
    last_heartbeat_at = models.DateTimeField(null=True, blank=True)
    heartbeat_seq = models.BigIntegerField(default=0)
    degraded_reason = models.CharField(max_length=256, blank=True)
    cpu_percent = models.FloatField(null=True, blank=True)
    gpu_percent = models.FloatField(null=True, blank=True)
    vram_used_mb = models.PositiveIntegerField(null=True, blank=True)
    vram_total_mb = models.PositiveIntegerField(null=True, blank=True)
    version = models.PositiveIntegerField(default=1)


class AvailabilityHistory(UuidModel):
    """Lịch sử chuyển availability để System đối soát (DEC-16.1)."""

    worker = models.ForeignKey(WorkerNode, on_delete=models.CASCADE,
                               related_name="availability_history")
    status = models.CharField(max_length=16, db_index=True)
    reason = models.CharField(max_length=128, blank=True)
    observed_at = models.DateTimeField(db_index=True)
