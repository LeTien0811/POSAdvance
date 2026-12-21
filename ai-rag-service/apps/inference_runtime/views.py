"""API inference_runtime: instances, leases, queue summary, quota (MCS-19, 42, 47).
Không có endpoint public chạy GPU/generate."""
from django.utils import timezone
from rest_framework import serializers
from rest_framework.views import APIView

from apps.common.authorization import require_permission
from apps.common.responses import (data_response, list_response,
                                   parse_limit)

from .models import GpuLease, ModelInstance
from .services import update_quota


class GpuQuotaRequestDTO(serializers.Serializer):
    maxQueuedJobs = serializers.IntegerField()
    maxActiveGenerations = serializers.IntegerField()
    maxTokensPerRequest = serializers.IntegerField()
    expectedVersion = serializers.IntegerField()


class RuntimeInstanceView(APIView):
    """GET /api/v1/runtime/instances?status=READY (MCS-19)."""

    def get(self, request):
        require_permission(request, "machine.runtime.read")
        instances = ModelInstance.objects.all().order_by("-updated_at")
        state = request.query_params.get("status", "")
        if state:
            instances = instances.filter(state=state)
        return list_response([{
            "instanceId": str(instance.id),
            "modelArtifactId": str(instance.artifact_id),
            "state": instance.state,
            "gpuDeviceKey": instance.gpu_device.device_key
            if instance.gpu_device else None,
            "peakVramMb": instance.peak_vram_mb,
            "lastHeartbeatAt": instance.last_heartbeat_at.isoformat()
            if instance.last_heartbeat_at else None,
        } for instance in instances[:parse_limit(request)]], request,
                             total=instances.count())


class GpuLeaseView(APIView):
    """GET /api/v1/runtime/gpu/leases?status=ACTIVE (MCS-42, ops)."""

    def get(self, request):
        require_permission(request, "machine.runtime.gpu.read")
        leases = GpuLease.objects.all().order_by("-created_at")
        lease_status = request.query_params.get("status", "")
        if lease_status:
            leases = leases.filter(status=lease_status)
        return list_response([{
            "leaseId": str(lease.id), "jobId": str(lease.job_id),
            "status": lease.status, "merchantId": lease.merchant_id,
            "expiresAt": lease.expires_at.isoformat(),
        } for lease in leases[:parse_limit(request)]], request,
                             total=leases.count())


class GpuQueueSummaryView(APIView):
    """GET /api/v1/runtime/gpu/queues/summary (MCS-47)."""

    def get(self, request):
        require_permission(request, "machine.runtime.gpu.read")
        return data_response({
            "activeLeases": GpuLease.objects.filter(
                status=GpuLease.Status.ACTIVE,
                expires_at__gt=timezone.now()).count(),
            "asOf": timezone.now().isoformat()})


class GpuQuotaView(APIView):
    """PATCH /api/v1/runtime/gpu/quotas/{tenantId} (MCS-47)."""

    def patch(self, request, tenant_id):
        context = require_permission(request, "machine.runtime.gpu.quota.manage")
        serializer = GpuQuotaRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        quota = update_quota(context.subject, tenant_id, data["maxQueuedJobs"],
                             data["maxActiveGenerations"],
                             data["maxTokensPerRequest"], data["expectedVersion"])
        return data_response({
            "merchantId": quota.merchant_id,
            "maxQueuedJobs": quota.max_queued_jobs,
            "maxActiveGenerations": quota.max_active_generations,
            "maxTokensPerRequest": quota.max_tokens_per_request,
            "version": quota.version})


class WorkerHeartbeatDTO(serializers.Serializer):
    """Heartbeat worker local; desiredState trong DTO bị bỏ qua có chủ đích."""

    heartbeatSeq = serializers.IntegerField()
    kind = serializers.CharField(required=False, default="BOTH")
    workerHealth = serializers.CharField(required=False, default="UNKNOWN")
    modelReadiness = serializers.CharField(required=False, default="UNKNOWN")
    modelRevision = serializers.CharField(required=False, allow_blank=True,
                                          default="")
    supportedTasks = serializers.ListField(
        child=serializers.CharField(), required=False, default=list)
    capacityTotal = serializers.IntegerField(required=False, default=0)
    capacityInUse = serializers.IntegerField(required=False, default=0)
    degradedReason = serializers.CharField(required=False, allow_blank=True,
                                           default="")
    cpuPercent = serializers.FloatField(required=False, allow_null=True,
                                        default=None)
    gpuPercent = serializers.FloatField(required=False, allow_null=True,
                                        default=None)
    vramUsedMb = serializers.IntegerField(required=False, allow_null=True,
                                          default=None)
    vramTotalMb = serializers.IntegerField(required=False, allow_null=True,
                                           default=None)


class DesiredStateDTO(serializers.Serializer):
    desiredState = serializers.CharField()
    reason = serializers.CharField(required=False, allow_blank=True, default="")


def _worker_payload(worker, include_detail: bool) -> dict:
    """DTO worker: Merchant không thấy metric GPU/CPU, System mới thấy."""
    from .services import worker_availability

    payload = {"workerSubject": worker.worker_subject, "kind": worker.kind,
               **worker_availability(worker).to_payload(include_detail)}
    if include_detail:
        payload.update({"cpuPercent": worker.cpu_percent,
                        "gpuPercent": worker.gpu_percent,
                        "vramUsedMb": worker.vram_used_mb,
                        "vramTotalMb": worker.vram_total_mb,
                        "degradedReason": worker.degraded_reason or None,
                        "desiredReason": worker.desired_reason or None})
    return payload


class AvailabilityView(APIView):
    """GET /api/v1/runtime/availability (DEC-16.1): trạng thái thân thiện.

    Đọc lịch sử/kết quả không đi qua cổng này nên offline không chặn đọc.
    """

    def get(self, request):
        context = require_permission(request, "machine.availability.read")
        from apps.ai_orchestration.capabilities import assistant_capabilities
        from .services import current_availability

        result = current_availability()
        return data_response({
            "status": result["status"], "label": result["label"],
            "lastHeartbeatAt": result["lastHeartbeatAt"],
            "asOf": result["asOf"],
            "capabilities": assistant_capabilities(context)})


class WorkerListView(APIView):
    """GET /api/v1/runtime/workers (System): chi tiết worker/availability."""

    def get(self, request):
        require_permission(request, "machine.runtime.read")
        from .models import WorkerNode

        workers = WorkerNode.objects.all().order_by("worker_subject")
        return list_response([_worker_payload(worker, True)
                              for worker in workers[:parse_limit(request)]],
                             request, total=workers.count())


class WorkerDetailView(APIView):
    """GET/PATCH /api/v1/runtime/workers/{workerSubject} (System)."""

    def get(self, request, worker_subject):
        require_permission(request, "machine.runtime.read", "worker_node",
                           worker_subject)
        from apps.common.errors import not_found

        from .models import WorkerNode

        worker = WorkerNode.objects.filter(
            worker_subject=worker_subject).first()
        if worker is None:
            raise not_found("Không tìm thấy worker.")
        return data_response(_worker_payload(worker, True))

    def patch(self, request, worker_subject):
        """Đặt lịch ngủ/bảo trì có bằng chứng; không suy từ mất kết nối."""
        context = require_permission(
            request, "machine.runtime.maintenance.manage", "worker_node",
            worker_subject)
        serializer = DesiredStateDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        from .services import set_desired_worker_state

        worker = set_desired_worker_state(
            context.subject, worker_subject,
            serializer.validated_data["desiredState"],
            serializer.validated_data["reason"])
        return data_response(_worker_payload(worker, True))


class WorkerHeartbeatView(APIView):
    """POST /api/v1/internal/worker/heartbeat: worker tự báo, auth riêng.

    Không phải endpoint public: chỉ danh tính worker trong allowlist.
    """

    def post(self, request):
        from apps.common.authorization import require_worker_identity

        identity = require_worker_identity(request, "machine.worker.heartbeat")
        serializer = WorkerHeartbeatDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        from .services import record_worker_heartbeat

        worker = record_worker_heartbeat(identity.subject, identity.client_id,
                                         serializer.validated_data)
        return data_response(_worker_payload(worker, True))
