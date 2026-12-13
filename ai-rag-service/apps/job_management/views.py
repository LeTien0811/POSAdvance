"""API job_management: summary, danh sách lỗi, attempts, retry/cancel/replay,
observability tổng hợp (MCS-20, 21, 22, 30, 45, 48). Chỉ đọc/quản trị có quyền;
client không tự ghi failure hay giả trạng thái job qua REST."""
from django.db.models import Count
from django.utils import timezone
from rest_framework import serializers, status
from rest_framework.views import APIView

from apps.common.authorization import require_permission
from apps.common.errors import not_found
from apps.common.responses import (data_response, list_response,
                                   parse_limit)

from .models import JobDeadLetter, WorkerJob
from .services import cancel_job, replay_dead_letter, retry_job


class JobCommandDTO(serializers.Serializer):
    reason = serializers.CharField(required=False, allow_blank=True, default="")
    expectedVersion = serializers.IntegerField()


class ReplayDTO(serializers.Serializer):
    reason = serializers.CharField(required=False, allow_blank=True, default="")
    expectedAttemptNo = serializers.IntegerField()
    fromStage = serializers.CharField(required=False, allow_blank=True, default="")


def _scoped_jobs(context):
    """Job chỉ hiện trong phạm vi đã xác minh; System actor thấy toàn hệ.

    Actor merchant không thấy job merchant khác kể cả trong count/list
    (scope trước paging/count, DEC-13/15).
    """
    jobs = WorkerJob.objects.all()
    if context.is_system_actor and not context.store_id:
        return jobs
    if not context.merchant_id:
        return jobs.none()
    groups = ["", context.group_id] if context.group_id else [""]
    jobs = jobs.filter(merchant_id=context.merchant_id, group_id__in=groups)
    if context.store_id:
        jobs = jobs.filter(store_id=context.store_id)
    return jobs


def _job_payload(job: WorkerJob) -> dict:
    """DTO job đã redacted: không payload gốc, không stacktrace/PII."""
    return {"jobId": str(job.id), "jobType": job.job_type, "status": job.status,
            "ownerModule": job.owner_module, "attemptNo": job.attempt_no,
            "progressPercent": job.progress_percent, "errorCode": job.error_code,
            "version": job.version, "updatedAt": job.updated_at.isoformat()}


class JobSummaryView(APIView):
    """GET /api/v1/jobs/summary (MCS-20): đếm theo trạng thái, kèm asOf."""

    def get(self, request):
        context = require_permission(request, "machine.job.monitor")
        scoped = _scoped_jobs(context)
        counts = {row["status"]: row["total"] for row in
                  scoped.values("status").annotate(total=Count("id"))}
        by_type = {row["job_type"]: row["total"] for row in
                   scoped.values("job_type").annotate(total=Count("id"))}
        return data_response({
            "queued": counts.get("QUEUED", 0), "running": counts.get("RUNNING", 0),
            "failed": counts.get("FAILED", 0) + counts.get("DEAD_LETTER", 0),
            "completed": counts.get("SUCCEEDED", 0), "byType": by_type,
            "asOf": timezone.now().isoformat()})


class JobListView(APIView):
    """GET /api/v1/jobs?status=FAILED (MCS-21): danh sách job lỗi đã redacted."""

    def get(self, request):
        context = require_permission(request, "machine.job.monitor")
        jobs = _scoped_jobs(context).order_by("-updated_at")
        job_type = request.query_params.get("jobType", "")
        if job_type:
            jobs = jobs.filter(job_type=job_type)
        status_filter = request.query_params.get("status", "")
        if status_filter:
            jobs = jobs.filter(status=status_filter)
        limit = parse_limit(request)
        return list_response([_job_payload(job) for job in jobs[:limit]],
                             request, total=jobs.count())


class JobAttemptsView(APIView):
    """GET /api/v1/jobs/{jobId}/attempts (MCS-22)."""

    def get(self, request, job_id):
        context = require_permission(request, "machine.job.monitor",
                                     "worker_job", str(job_id))
        job = _scoped_jobs(context).filter(id=job_id).first()
        if job is None:
            raise not_found("Không tìm thấy job.")
        attempts = [{
            "attemptNo": attempt.attempt_no, "status": attempt.status,
            "errorCode": attempt.error_code, "retryable": attempt.retryable,
            "nextRetryAt": attempt.next_retry_at.isoformat()
            if attempt.next_retry_at else None,
        } for attempt in job.attempts.order_by("attempt_no")]
        return data_response({"jobId": str(job.id), "attempts": attempts})


class JobRetryView(APIView):
    """POST /api/v1/jobs/{jobId}/retry (MCS-30)."""

    def post(self, request, job_id):
        context = require_permission(request, "machine.job.retry",
                                     "worker_job", str(job_id))
        serializer = JobCommandDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        if not _scoped_jobs(context).filter(id=job_id).exists():
            raise not_found("Không tìm thấy job.")
        job = retry_job(context.subject, job_id,
                        serializer.validated_data["expectedVersion"],
                        serializer.validated_data["reason"])
        return data_response(_job_payload(job), status.HTTP_202_ACCEPTED)


class JobCancelView(APIView):
    """POST /api/v1/jobs/{jobId}/cancel (MCS-30)."""

    def post(self, request, job_id):
        context = require_permission(request, "machine.job.cancel",
                                     "worker_job", str(job_id))
        serializer = JobCommandDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        if not _scoped_jobs(context).filter(id=job_id).exists():
            raise not_found("Không tìm thấy job.")
        job = cancel_job(context.subject, job_id,
                         serializer.validated_data["expectedVersion"],
                         serializer.validated_data["reason"])
        return data_response(_job_payload(job), status.HTTP_202_ACCEPTED)


class DeadLetterListView(APIView):
    """GET /api/v1/admin/jobs/dead-letters (MCS-45)."""

    def get(self, request):
        context = require_permission(request, "machine.job.replay.admin")
        limit = parse_limit(request)
        letters = JobDeadLetter.objects.filter(replayed_at__isnull=True)
        if not context.is_system_actor or context.store_id:
            letters = letters.filter(job__in=_scoped_jobs(context))
        total = letters.count()
        letters = letters[:limit]
        return list_response([{
            "deadLetterId": str(letter.id),
            "jobId": str(letter.job_id) if letter.job_id else None,
            "eventId": letter.event_id, "topic": letter.topic,
            "errorCode": letter.error_code,
            "createdAt": letter.created_at.isoformat()} for letter in letters],
                             request, total=total)


class JobReplayView(APIView):
    """POST /api/v1/admin/jobs/{jobId}/replay (MCS-45)."""

    def post(self, request, job_id):
        context = require_permission(request, "machine.job.replay.admin",
                                     "worker_job", str(job_id))
        serializer = ReplayDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        if not _scoped_jobs(context).filter(id=job_id).exists():
            raise not_found("Không tìm thấy job.")
        job = replay_dead_letter(context.subject, job_id,
                                 serializer.validated_data["expectedAttemptNo"],
                                 serializer.validated_data["reason"])
        return data_response(_job_payload(job), status.HTTP_202_ACCEPTED)


class ObservabilityView(APIView):
    """GET /api/v1/admin/observability/ai-pipeline (MCS-48).

    Số liệu lấy từ DB job/DLQ; metric telemetry ngoài (Kafka lag, p95) chưa
    có nguồn nên trả UNKNOWN thay vì 0 giả (BLOCKED_DECISION nguồn telemetry).
    """

    def get(self, request):
        require_permission(request, "machine.operations.observe")
        return data_response({
            "failedJobs": WorkerJob.objects.filter(
                status__in=["FAILED", "DEAD_LETTER"]).count(),
            "queuedJobs": WorkerJob.objects.filter(status="QUEUED").count(),
            "outboxLag": "UNKNOWN", "consumerLag": "UNKNOWN",
            "gpuQueueDepth": "UNKNOWN", "p95LatencyMs": "UNKNOWN",
            "asOf": timezone.now().isoformat()})


class JobDetailView(APIView):
    """GET /api/v1/jobs/{jobId} (BUG-007): chi tiết job trong phạm vi."""

    def get(self, request, job_id):
        context = require_permission(request, "machine.job.monitor",
                                     "worker_job", str(job_id))
        job = _scoped_jobs(context).filter(id=job_id).first()
        if job is None:
            raise not_found("Không tìm thấy job.")
        payload = _job_payload(job)
        payload.update({
            "resourceId": job.resource_id, "merchantId": job.merchant_id or None,
            "maxAttempts": job.max_attempts,
            "leaseExpiresAt": job.lease_expires_at.isoformat()
            if job.lease_expires_at else None,
            "resultRef": job.result_ref or None,
            "createdAt": job.created_at.isoformat()})
        return data_response(payload)


class WorkerClaimDTO(serializers.Serializer):
    jobTypes = serializers.ListField(child=serializers.CharField(),
                                     required=False, default=list)


class WorkerLeaseDTO(serializers.Serializer):
    fencingToken = serializers.IntegerField()


class WorkerResultDTO(serializers.Serializer):
    fencingToken = serializers.IntegerField()
    resultRef = serializers.CharField(required=False, allow_blank=True,
                                      default="")
    resultHash = serializers.CharField(required=False, allow_blank=True,
                                       default="")


class WorkerFailureDTO(serializers.Serializer):
    fencingToken = serializers.IntegerField()
    attemptNo = serializers.IntegerField()
    errorCode = serializers.CharField(max_length=128)
    retryable = serializers.BooleanField(default=False)
    checkpointRef = serializers.CharField(required=False, allow_blank=True,
                                          default="")


def _worker_identity(request, capability):
    """Danh tính worker từ JWT service account, không tin header client."""
    from apps.common.authorization import require_worker_identity

    return require_worker_identity(request, capability)


class WorkerJobClaimView(APIView):
    """POST /api/v1/internal/worker/jobs/claim: worker pull một job."""

    def post(self, request):
        identity = _worker_identity(request, "machine.worker.claim")
        serializer = WorkerClaimDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        from apps.common.authorization import AuthorizationUnavailable
        from apps.common.errors import MachineServiceError

        from .services import claim_next_job

        try:
            job = claim_next_job(identity.subject,
                                 serializer.validated_data["jobTypes"])
        except AuthorizationUnavailable as exc:
            raise MachineServiceError(
                "AUTHORIZATION_UNAVAILABLE",
                "Không revalidate được quyền; chưa claim job.",
                http_status=503) from exc
        if job is None:
            return data_response({"job": None})
        payload = _job_payload(job)
        payload.update({"resourceId": job.resource_id,
                        "fencingToken": job.fencing_token,
                        "leaseExpiresAt": job.lease_expires_at.isoformat()})
        return data_response({"job": payload})


class WorkerJobHeartbeatView(APIView):
    """POST /api/v1/internal/worker/jobs/{jobId}/heartbeat."""

    def post(self, request, job_id):
        identity = _worker_identity(request, "machine.worker.heartbeat")
        serializer = WorkerLeaseDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        from .services import heartbeat_job

        return data_response(heartbeat_job(
            job_id, identity.subject, serializer.validated_data["fencingToken"]))


class WorkerJobResultView(APIView):
    """POST /api/v1/internal/worker/jobs/{jobId}/result: commit idempotent."""

    def post(self, request, job_id):
        identity = _worker_identity(request, "machine.worker.result")
        serializer = WorkerResultDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        from apps.common.authorization import AuthorizationUnavailable
        from apps.common.errors import MachineServiceError
        from .services import commit_job_result

        data = serializer.validated_data
        try:
            job = commit_job_result(job_id, identity.subject, data["fencingToken"],
                                    data["resultRef"], data["resultHash"])
        except AuthorizationUnavailable as exc:
            raise MachineServiceError(
                "AUTHORIZATION_UNAVAILABLE",
                "Không revalidate được quyền; kết quả chưa công bố.",
                http_status=503) from exc
        return data_response(_job_payload(job))


class WorkerJobFailureView(APIView):
    """POST /api/v1/internal/worker/jobs/{jobId}/failure (MCS-22 nội bộ)."""

    def post(self, request, job_id):
        identity = _worker_identity(request, "machine.worker.result")
        serializer = WorkerFailureDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        from .services import record_failure

        data = serializer.validated_data
        attempt = record_failure(
            job_id, data["attemptNo"], data["errorCode"], data["retryable"],
            data["checkpointRef"], worker_id=identity.subject,
            fencing_token=data["fencingToken"])
        return data_response({"jobId": str(job_id),
                              "attemptNo": attempt.attempt_no,
                              "status": attempt.status})
