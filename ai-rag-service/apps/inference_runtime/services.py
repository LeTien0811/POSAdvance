"""Scheduler GPU: lease, quota, fairness tối thiểu (MCS-42, 47).

MVP một generation in-flight trên RTX 4050 6GB. Thuật toán weighted fair
chi tiết và giá trị quota mặc định chưa chốt: ứng viên dùng aging theo thời
gian chờ + priority phía server, ghi BLOCKED_DECISION trong Matrix.
"""
from __future__ import annotations

import secrets
from datetime import timedelta

from django.conf import settings
from django.db import transaction
from django.utils import timezone

from apps.common.errors import MachineServiceError, conflict
from apps.data_governance.services import record_audit

from .models import GpuDevice, GpuLease, GpuQuota


def check_quota(merchant_id: str, queued_count: int) -> None:
    """Chặn admission khi vượt hạn mức hàng đợi của tenant (429)."""
    if not merchant_id:
        return
    quota = GpuQuota.objects.filter(merchant_id=merchant_id).first()
    limit = quota.max_queued_jobs if quota else settings.AI_MAX_QUEUED_PER_MERCHANT
    if queued_count >= limit:
        raise MachineServiceError(
            "QUOTA_EXCEEDED", "Vượt hạn mức hàng đợi AI của merchant.",
            http_status=429)


@transaction.atomic
def acquire_gpu_lease(job_id, request_id, merchant_id: str,
                      worker_subject: str = "") -> GpuLease | None:
    """Cấp lease nếu còn slot generation; hết slot trả None để job chờ (QUEUED),
    không khóa Kafka partition chờ GPU."""
    device = (GpuDevice.objects.select_for_update()
              .filter(status="READY").order_by("device_key").first())
    if device is None:
        return None
    now = timezone.now()
    GpuLease.objects.filter(status=GpuLease.Status.ACTIVE,
                            expires_at__lte=now).update(
        status=GpuLease.Status.EXPIRED)
    active = GpuLease.objects.filter(
        gpu_device=device, status=GpuLease.Status.ACTIVE).count()
    if active >= settings.GPU_MAX_CONCURRENT_GENERATIONS:
        return None
    # Epoch tăng theo số lease đã cấp cho job: completion epoch cũ bị loại.
    epoch = GpuLease.objects.filter(job_id=job_id).count() + 1
    return GpuLease.objects.create(
        gpu_device=device, job_id=job_id, request_id=request_id,
        merchant_id=merchant_id or "", worker_subject=worker_subject or "",
        fencing_epoch=epoch, generation_token=secrets.token_hex(16),
        expires_at=now + timedelta(seconds=settings.GPU_LEASE_SECONDS))


@transaction.atomic
def release_gpu_lease(lease_id, generation_token: str) -> None:
    """Giải phóng lease đúng fencing token; worker cũ không giải phóng lease mới."""
    lease = GpuLease.objects.select_for_update().filter(id=lease_id).first()
    if lease is None:
        return
    if lease.generation_token != generation_token:
        raise conflict("STALE_LEASE", "Lease đã thuộc worker khác.")
    lease.status = GpuLease.Status.RELEASED
    lease.save(update_fields=["status", "updated_at"])


@transaction.atomic
def update_quota(actor_subject: str, merchant_id: str, max_queued_jobs: int,
                 max_active_generations: int, max_tokens_per_request: int,
                 expected_version: int) -> GpuQuota:
    """Cập nhật quota tenant có optimistic concurrency (MCS-47)."""
    quota, _ = GpuQuota.objects.get_or_create(merchant_id=merchant_id)
    if quota.version != expected_version:
        raise MachineServiceError("QUOTA_VERSION_CONFLICT",
                                  "Quota đã thay đổi, vui lòng tải lại.",
                                  http_status=412)
    if max_queued_jobs < 0 or max_active_generations < 1 or max_tokens_per_request < 1:
        raise conflict("INVALID_GPU_QUOTA", "Giá trị quota không hợp lệ.")
    quota.max_queued_jobs = max_queued_jobs
    quota.max_active_generations = max_active_generations
    quota.max_tokens_per_request = max_tokens_per_request
    quota.version += 1
    quota.save()
    record_audit("gpu_quota.updated", actor_subject=actor_subject,
                 merchant_id=merchant_id, resource_type="gpu_quota",
                 resource_id=quota.id)
    return quota


# --- Worker registry / heartbeat / availability (DEC-16/16.1, MCS-19/42/47) ---

def _heartbeat_stale_seconds() -> float:
    """Ngưỡng heartbeat cũ là cấu hình DEC-19; mặc định bảo thủ 90 giây."""
    return float(getattr(settings, "WORKER_HEARTBEAT_STALE_SECONDS", 90))


def worker_availability(worker, now=None):
    """Availability canonical của một worker tại thời điểm now."""
    from .availability import derive_availability

    return derive_availability(
        desired_state=worker.desired_state,
        desired_evidence=bool(worker.desired_by_subject and worker.desired_at),
        last_heartbeat_at=worker.last_heartbeat_at,
        now=now or timezone.now(),
        stale_after_seconds=_heartbeat_stale_seconds(),
        worker_health=worker.worker_health,
        model_readiness=worker.model_readiness,
        capacity_total=worker.capacity_total,
        capacity_in_use=worker.capacity_in_use,
        model_revision=worker.model_revision,
        supported_tasks=worker.supported_tasks)


def _record_availability_change(worker, before_status: str) -> None:
    """Ghi lịch sử khi availability đổi; không ghi trùng mỗi heartbeat."""
    from .models import AvailabilityHistory

    view = worker_availability(worker)
    if view.status != before_status:
        AvailabilityHistory.objects.create(
            worker=worker, status=view.status, reason=view.reason,
            observed_at=timezone.now())


@transaction.atomic
def record_worker_heartbeat(worker_subject: str, client_id: str,
                            heartbeat: dict):
    """Nhận heartbeat worker đã xác minh danh tính (MCS-19/42).

    Seq phải tăng đơn điệu: heartbeat cũ/trùng bị từ chối để không hồi sinh
    trạng thái READY cũ. Worker tự khai desired_state qua heartbeat không
    được tin: ngủ/bảo trì chỉ qua set_desired_worker_state có bằng chứng.
    """
    from apps.common.enums import ModelReadiness, WorkerHealth

    from .models import WorkerNode

    seq = int(heartbeat.get("heartbeatSeq") or 0)
    worker, _ = WorkerNode.objects.select_for_update().get_or_create(
        worker_subject=worker_subject)
    if seq <= worker.heartbeat_seq and worker.last_heartbeat_at is not None:
        raise conflict("STALE_HEARTBEAT",
                       "Heartbeat cũ không ghi đè trạng thái mới.")
    before = worker_availability(worker).status
    health = str(heartbeat.get("workerHealth") or WorkerHealth.UNKNOWN).upper()
    readiness = str(heartbeat.get("modelReadiness")
                    or ModelReadiness.UNKNOWN).upper()
    worker.client_id = client_id or worker.client_id
    worker.kind = str(heartbeat.get("kind") or worker.kind).upper()
    if worker.kind not in WorkerNode.Kind.values:
        raise conflict("INVALID_WORKER_KIND", "kind worker không hợp lệ.")
    worker.worker_health = (health if health in WorkerHealth.values
                            else WorkerHealth.UNKNOWN)
    worker.model_readiness = (readiness if readiness in ModelReadiness.values
                              else ModelReadiness.UNKNOWN)
    worker.model_revision = str(heartbeat.get("modelRevision") or "")
    worker.supported_tasks = [str(item) for item in
                              (heartbeat.get("supportedTasks") or [])][:32]
    worker.capacity_total = max(0, int(heartbeat.get("capacityTotal") or 0))
    worker.capacity_in_use = max(0, int(heartbeat.get("capacityInUse") or 0))
    worker.degraded_reason = str(heartbeat.get("degradedReason") or "")[:256]
    # Metric thiếu giữ null, không điền 0 giả.
    worker.cpu_percent = heartbeat.get("cpuPercent")
    worker.gpu_percent = heartbeat.get("gpuPercent")
    worker.vram_used_mb = heartbeat.get("vramUsedMb")
    worker.vram_total_mb = heartbeat.get("vramTotalMb")
    worker.heartbeat_seq = seq
    worker.last_heartbeat_at = timezone.now()
    worker.version += 1
    worker.save()
    _record_availability_change(worker, before)
    return worker


@transaction.atomic
def set_desired_worker_state(actor_subject: str, worker_subject: str,
                             desired_state: str, reason: str):
    """Đặt lịch ngủ/bảo trì/chạy có bằng chứng operator (DEC-16.1).

    Đây là đường duy nhất tạo SLEEPING/MAINTENANCE; mất heartbeat không
    bao giờ tự thành SLEEPING.
    """
    from apps.common.enums import DesiredWorkerState

    from .models import WorkerNode

    if desired_state not in DesiredWorkerState.values:
        raise conflict("INVALID_DESIRED_STATE", "desiredState không hợp lệ.")
    if desired_state != DesiredWorkerState.RUNNING and not (reason or "").strip():
        raise conflict("DESIRED_STATE_REASON_REQUIRED",
                       "Ngủ/bảo trì phải có lý do làm bằng chứng.")
    worker = WorkerNode.objects.select_for_update().filter(
        worker_subject=worker_subject).first()
    if worker is None:
        from apps.common.errors import not_found

        raise not_found("Không tìm thấy worker.")
    before = worker_availability(worker).status
    worker.desired_state = desired_state
    worker.desired_reason = (reason or "")[:256]
    worker.desired_by_subject = actor_subject
    worker.desired_at = timezone.now()
    worker.version += 1
    worker.save(update_fields=["desired_state", "desired_reason",
                               "desired_by_subject", "desired_at", "version",
                               "updated_at"])
    _record_availability_change(worker, before)
    record_audit("worker.desired_state_changed", actor_subject=actor_subject,
                 resource_type="worker_node", resource_id=worker.id,
                 detail={"desiredState": desired_state})
    return worker


def current_availability(now=None) -> dict:
    """Availability toàn hệ do Machine Service sở hữu (DEC-16.1).

    Chỉ phục vụ hiển thị/queue policy; không dùng để chặn đọc lịch sử,
    tài liệu hay kết quả đã lưu khi worker offline.
    """
    from .availability import aggregate_availability
    from .models import WorkerNode

    moment = now or timezone.now()
    views = [worker_availability(worker, moment)
             for worker in WorkerNode.objects.all().order_by("worker_subject")]
    status_value = aggregate_availability(views)
    from apps.common.enums import AVAILABILITY_FRIENDLY_LABEL

    freshest = max((view.last_heartbeat_at for view in views
                    if view.last_heartbeat_at), default=None)
    return {"status": status_value,
            "label": AVAILABILITY_FRIENDLY_LABEL[status_value],
            "lastHeartbeatAt": freshest.isoformat() if freshest else None,
            "asOf": moment.isoformat(),
            "workers": views}


@transaction.atomic
def renew_gpu_lease(lease_id, generation_token: str, worker_subject: str = ""):
    """Gia hạn lease đúng fencing token + worker; lease hết hạn không hồi sinh."""
    lease = GpuLease.objects.select_for_update().filter(id=lease_id).first()
    if lease is None:
        raise conflict("STALE_LEASE", "Lease không còn tồn tại.")
    if lease.generation_token != generation_token:
        raise conflict("STALE_LEASE", "Lease đã thuộc worker khác.")
    if worker_subject and lease.worker_subject != worker_subject:
        raise conflict("STALE_LEASE", "Lease không thuộc worker này.")
    now = timezone.now()
    if lease.status != GpuLease.Status.ACTIVE or lease.expires_at <= now:
        raise conflict("STALE_LEASE", "Lease đã hết hạn, phải claim lại.")
    lease.expires_at = now + timedelta(seconds=settings.GPU_LEASE_SECONDS)
    lease.renewed_at = now
    lease.save(update_fields=["expires_at", "renewed_at", "updated_at"])
    return lease


@transaction.atomic
def expire_stale_gpu_leases(now=None) -> int:
    """Đánh dấu lease GPU hết hạn để job được cấp lại (reassign, MCS-42)."""
    moment = now or timezone.now()
    return GpuLease.objects.filter(
        status=GpuLease.Status.ACTIVE, expires_at__lte=moment).update(
        status=GpuLease.Status.EXPIRED)
