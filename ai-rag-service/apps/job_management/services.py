"""Dịch vụ job_management: tạo job, ghi failure, retry/cancel/replay.

Retry dùng backoff mũ + jitter có giới hạn; giá trị mặc định là cấu hình
vận hành (env), không phải quy tắc nghiệp vụ đã chốt trong đặc tả.
"""
from __future__ import annotations

import random
from datetime import timedelta

from django.conf import settings
from django.db import transaction
from django.utils import timezone

from apps.common.errors import conflict, not_found
from apps.data_governance.services import record_audit

from .models import JobAttempt, JobDeadLetter, JobRetrySchedule, WorkerJob

TERMINAL_STATUSES = {WorkerJob.Status.SUCCEEDED, WorkerJob.Status.CANCELLED,
                     WorkerJob.Status.DEAD_LETTER}


def _backoff_seconds(attempt_no: int) -> float:
    """Backoff mũ có trần + jitter để tránh dồn retry cùng lúc."""
    base = settings.JOB_RETRY_BASE_SECONDS
    cap = settings.JOB_RETRY_MAX_SECONDS
    return min(cap, base * (2 ** max(0, attempt_no - 1))) + random.uniform(0, base)


@transaction.atomic
def create_job(owner_module: str, job_type: str, resource_id: str,
               merchant_id: str = "", group_id: str = "", priority: int = 0,
               idempotency_key: str = "", correlation_id: str = "",
               requested_by_subject: str = "", store_id: str = "") -> WorkerJob:
    """Tạo job idempotent theo owner + idempotency key (nếu có)."""
    if idempotency_key:
        existing = WorkerJob.objects.filter(
            owner_module=owner_module, idempotency_key=idempotency_key).first()
        if existing is not None:
            if (existing.merchant_id != (merchant_id or "") or existing.group_id != (group_id or "")
                    or existing.store_id != store_id or existing.requested_by_subject != requested_by_subject
                    or existing.resource_id != str(resource_id) or existing.job_type != job_type):
                raise conflict("IDEMPOTENCY_CONFLICT", "Khóa job đã dùng cho phạm vi hoặc lệnh khác.")
            return existing
    return WorkerJob.objects.create(
        owner_module=owner_module, job_type=job_type, resource_id=str(resource_id),
        merchant_id=merchant_id or "", group_id=group_id or "", store_id=store_id, priority=priority,
        idempotency_key=idempotency_key or "", correlation_id=correlation_id or "",
        requested_by_subject=requested_by_subject or "",
        max_attempts=settings.JOB_MAX_ATTEMPTS)


@transaction.atomic
def record_failure(job_id, attempt_no: int, error_code: str, retryable: bool,
                   checkpoint_ref: str = "", worker_id: str = "",
                   fencing_token: int | None = None) -> JobAttempt:
    """Ghi failure từ worker (MCS-22): idempotent, retry hoặc DLQ khi hết lượt.

    Public client không gọi được hàm này qua REST; chỉ worker nội bộ dùng.
    error_code phải đã redacted, không chứa token/PII/stacktrace gốc.
    """
    job = WorkerJob.objects.select_for_update().filter(id=job_id).first()
    if job is None:
        raise not_found("Không tìm thấy job.")
    if attempt_no < job.attempt_no:
        raise conflict("STALE_ATTEMPT", "Attempt cũ không ghi đè trạng thái mới.")
    if fencing_token is not None and (
            job.fencing_token != int(fencing_token)
            or (worker_id and job.leased_by_worker != worker_id)):
        raise conflict("STALE_FENCING_TOKEN",
                       "Worker cũ không ghi failure cho lease mới.")
    if job.status in TERMINAL_STATUSES:
        raise conflict("INVALID_JOB_STATE", "Job đã kết thúc.")
    next_retry_at = None
    if retryable and attempt_no < job.max_attempts:
        job_status = WorkerJob.Status.RETRY_SCHEDULED
        next_retry_at = timezone.now() + timedelta(seconds=_backoff_seconds(attempt_no))
        JobRetrySchedule.objects.create(job=job, retry_at=next_retry_at,
                                        reason=error_code)
    elif retryable:
        job_status = WorkerJob.Status.DEAD_LETTER
        JobDeadLetter.objects.create(job=job, error_code=error_code,
                                     payload_ref=checkpoint_ref)
    else:
        job_status = WorkerJob.Status.FAILED
    attempt, _ = JobAttempt.objects.update_or_create(
        job=job, attempt_no=attempt_no,
        defaults={"status": job_status, "error_code": error_code,
                  "retryable": retryable, "checkpoint_ref": checkpoint_ref,
                  "worker_id": worker_id, "next_retry_at": next_retry_at,
                  "finished_at": timezone.now()})
    job.status = job_status
    job.attempt_no = attempt_no
    job.error_code = error_code
    job.version += 1
    job.leased_by_worker = ""
    job.lease_expires_at = None
    job.save(update_fields=["status", "attempt_no", "error_code", "version",
                            "leased_by_worker", "lease_expires_at",
                            "updated_at"])
    return attempt


def _version_conflict():
    """412 khi expectedVersion không khớp (optimistic concurrency)."""
    from apps.common.errors import MachineServiceError

    return MachineServiceError("STALE_JOB_VERSION",
                               "Phiên bản job đã thay đổi, vui lòng tải lại.",
                               http_status=412)



@transaction.atomic
def retry_job(actor_subject: str, job_id, expected_version: int, reason: str) -> WorkerJob:
    """Retry thủ công từ checkpoint (MCS-30); không retry job đã thành công."""
    job = WorkerJob.objects.select_for_update().filter(id=job_id).first()
    if job is None:
        raise not_found("Không tìm thấy job.")
    if job.version != expected_version:
        raise _version_conflict()
    if job.status in TERMINAL_STATUSES or job.status == WorkerJob.Status.RUNNING:
        raise conflict("INVALID_JOB_STATE", "Job ở trạng thái không retry được.")
    job.status = WorkerJob.Status.QUEUED
    job.attempt_no += 1
    job.version += 1
    job.save(update_fields=["status", "attempt_no", "version", "updated_at"])
    record_audit("job.retry", actor_subject=actor_subject,
                 merchant_id=job.merchant_id, resource_type="worker_job",
                 resource_id=job.id, detail={"reason": reason[:200]})
    return job


@transaction.atomic
def cancel_job(actor_subject: str, job_id, expected_version: int, reason: str) -> WorkerJob:
    """Hủy hợp tác (cooperative): RUNNING chuyển CANCEL_REQUESTED (MCS-30)."""
    job = WorkerJob.objects.select_for_update().filter(id=job_id).first()
    if job is None:
        raise not_found("Không tìm thấy job.")
    if job.version != expected_version:
        raise _version_conflict()
    if job.status in TERMINAL_STATUSES:
        raise conflict("INVALID_JOB_STATE", "Job đã kết thúc, không hủy được.")
    job.status = (WorkerJob.Status.CANCEL_REQUESTED
                  if job.status == WorkerJob.Status.RUNNING
                  else WorkerJob.Status.CANCELLED)
    job.version += 1
    job.save(update_fields=["status", "version", "updated_at"])
    record_audit("job.cancel", actor_subject=actor_subject,
                 merchant_id=job.merchant_id, resource_type="worker_job",
                 resource_id=job.id, detail={"reason": reason[:200]})
    return job


@transaction.atomic
def replay_dead_letter(actor_subject: str, job_id, expected_attempt_no: int,
                       reason: str) -> WorkerJob:
    """Operator replay DLQ có duyệt + audit (MCS-45); không vượt tenant/permission
    vì quyền đã kiểm ở view và job giữ nguyên phạm vi merchant gốc."""
    job = WorkerJob.objects.select_for_update().filter(id=job_id).first()
    if job is None:
        raise not_found("Không tìm thấy job.")
    if job.status != WorkerJob.Status.DEAD_LETTER:
        raise conflict("JOB_NOT_REPLAYABLE", "Chỉ job trong DLQ mới replay được.")
    if job.attempt_no != expected_attempt_no:
        raise conflict("JOB_NOT_REPLAYABLE", "Attempt đã thay đổi kể từ lúc xem DLQ.")
    job.status = WorkerJob.Status.QUEUED
    job.attempt_no += 1
    job.version += 1
    job.save(update_fields=["status", "attempt_no", "version", "updated_at"])
    JobDeadLetter.objects.filter(job=job, replayed_at__isnull=True).update(
        replayed_at=timezone.now(), replayed_by_subject=actor_subject)
    record_audit("job.replay", actor_subject=actor_subject,
                 merchant_id=job.merchant_id, resource_type="worker_job",
                 resource_id=job.id, detail={"reason": reason[:200]})
    return job


# --- Lease/claim/fencing cho worker local pull (DEC-16, MCS-30/42/45) ---

def _lease_seconds() -> int:
    """Thời hạn lease job là cấu hình DEC-19; mặc định bảo thủ 300 giây."""
    return int(getattr(settings, "JOB_LEASE_SECONDS", 300))


def _revalidate_job_actor(job: WorkerJob, revalidator) -> None:
    """Revalidate quyền actor gốc trước claim/execute (DEC-15).

    Deny (403) ném AuthorizationDenied để caller hủy job/suppress;
    unavailable (503) ném AuthorizationUnavailable để job ở lại hàng đợi.
    Job merchant thiếu actor gốc là fail-closed, không chạy mù.
    """
    from apps.common.authorization import (PERMISSION_JOB_EXECUTE,
                                           AuthorizationDenied,
                                           revalidate_actor_permission)

    if revalidator is not None:
        revalidator(job)
        return
    if not job.group_id and not job.merchant_id and not job.store_id and not job.requested_by_subject:
        return  # Job hệ thống nội bộ, không dữ liệu tenant.
    if not job.requested_by_subject:
        raise AuthorizationDenied("Job merchant thiếu actor gốc để revalidate")
    context = revalidate_actor_permission(
        job.requested_by_subject, PERMISSION_JOB_EXECUTE,
        "worker_job", str(job.id), merchant_id=job.merchant_id or None,
        group_id=job.group_id or None, store_id=job.store_id or None)
    if (context.store_id and context.store_id != job.store_id
            or job.store_id and context.store_id != job.store_id
            or job.group_id and job.group_id != context.group_id):
        raise AuthorizationDenied("Phạm vi job không khớp context đã xác minh")


def _claimable_jobs(now, job_types):
    """Job chờ hoặc lease đã hết hạn (reassign), ưu tiên rồi FIFO."""
    from django.db.models import Q

    query = WorkerJob.objects.filter(
        Q(status__in=[WorkerJob.Status.QUEUED,
                      WorkerJob.Status.RETRY_SCHEDULED])
        | Q(status=WorkerJob.Status.RUNNING, lease_expires_at__lte=now))
    if job_types:
        query = query.filter(job_type__in=list(job_types))
    return query.order_by("-priority", "created_at")


@transaction.atomic
def claim_next_job(worker_subject: str, job_types=(), revalidator=None):
    """Worker pull/claim một job: cấp lease + fencing token mới (DEC-16).

    Trả None khi không có job claim được. Quyền actor gốc bị thu hồi thì
    job bị hủy và thử job kế; Authorization outage thì ném 503, không claim.
    """
    from apps.common.authorization import AuthorizationDenied

    now = timezone.now()
    candidates = list(_claimable_jobs(now, job_types)
                      .select_for_update(skip_locked=True)[:20])
    for job in candidates:
        if job.status == WorkerJob.Status.RETRY_SCHEDULED:
            due = job.retry_schedules.filter(
                dispatched_at__isnull=True, retry_at__lte=now).exists()
            if not due and job.attempt_no > 0:
                continue
        try:
            _revalidate_job_actor(job, revalidator)
        except AuthorizationDenied:
            job.status = WorkerJob.Status.CANCELLED
            job.error_code = "AUTHORIZATION_REVOKED"
            job.leased_by_worker = ""
            job.lease_expires_at = None
            job.version += 1
            job.save(update_fields=["status", "error_code", "leased_by_worker",
                                    "lease_expires_at", "version", "updated_at"])
            continue
        job.status = WorkerJob.Status.RUNNING
        job.attempt_no += 1
        job.fencing_token += 1
        job.leased_by_worker = worker_subject
        job.lease_expires_at = now + timedelta(seconds=_lease_seconds())
        job.heartbeat_at = now
        job.version += 1
        job.save(update_fields=["status", "attempt_no", "fencing_token",
                                "leased_by_worker", "lease_expires_at",
                                "heartbeat_at", "version", "updated_at"])
        JobAttempt.objects.update_or_create(
            job=job, attempt_no=job.attempt_no,
            defaults={"status": WorkerJob.Status.RUNNING,
                      "worker_id": worker_subject,
                      "fencing_token": job.fencing_token,
                      "started_at": now, "finished_at": None})
        return job
    return None


def _locked_leased_job(job_id, worker_subject: str, fencing_token: int):
    """Khóa job và kiểm fencing: worker/token cũ hoặc lease hết hạn bị loại."""
    job = WorkerJob.objects.select_for_update().filter(id=job_id).first()
    if job is None:
        raise not_found("Không tìm thấy job.")
    if job.fencing_token != int(fencing_token) or \
            job.leased_by_worker != worker_subject:
        raise conflict("STALE_FENCING_TOKEN",
                       "Lease đã thuộc worker khác; kết quả cũ bị từ chối.")
    if job.lease_expires_at is None or job.lease_expires_at <= timezone.now():
        raise conflict("LEASE_EXPIRED", "Lease đã hết hạn, phải claim lại.")
    return job


@transaction.atomic
def heartbeat_job(job_id, worker_subject: str, fencing_token: int) -> dict:
    """Gia hạn lease; trả cờ hủy hợp tác để worker dừng an toàn (MCS-30)."""
    job = _locked_leased_job(job_id, worker_subject, fencing_token)
    now = timezone.now()
    job.heartbeat_at = now
    job.lease_expires_at = now + timedelta(seconds=_lease_seconds())
    job.save(update_fields=["heartbeat_at", "lease_expires_at", "updated_at"])
    return {"jobId": str(job.id), "status": job.status,
            "cancelRequested": job.status == WorkerJob.Status.CANCEL_REQUESTED,
            "leaseExpiresAt": job.lease_expires_at.isoformat(),
            "fencingToken": job.fencing_token}


@transaction.atomic
def save_job_checkpoint(job_id, worker_subject: str, fencing_token: int,
                        stage: str, checkpoint: dict):
    """Ghi checkpoint bền vững; chỉ chủ lease hiện tại mới ghi được."""
    from .models import JobCheckpoint

    job = _locked_leased_job(job_id, worker_subject, fencing_token)
    record, created = JobCheckpoint.objects.get_or_create(
        job=job, stage=stage)
    if not created:
        record.version += 1
    record.fencing_token = job.fencing_token
    record.checkpoint = checkpoint or {}
    record.save()
    return record


def commit_job_result(job_id, worker_subject: str, fencing_token: int,
                      result_ref: str, result_hash: str,
                      revalidator=None) -> WorkerJob:
    job = _commit_job_result(job_id, worker_subject, fencing_token,
                             result_ref, result_hash, revalidator)
    # Báo lỗi sau khi transaction lưu trạng thái hủy đã kết thúc.
    if job.status == WorkerJob.Status.CANCELLED:
        if job.error_code == "AUTHORIZATION_REVOKED":
            raise conflict("AUTHORIZATION_REVOKED", "Quyền đã bị thu hồi.")
        raise conflict("JOB_CANCELLED", "Job đã bị hủy.")
    return job


@transaction.atomic
def _commit_job_result(job_id, worker_subject, fencing_token,
                       result_ref, result_hash, revalidator):
    from apps.common.authorization import AuthorizationDenied

    job = WorkerJob.objects.select_for_update().filter(id=job_id).first()
    if job is None:
        raise not_found("Không tìm thấy job.")
    if (not worker_subject or job.fencing_token != int(fencing_token)
            or job.leased_by_worker != worker_subject):
        raise conflict("STALE_FENCING_TOKEN", "Lease đã thuộc worker khác.")
    if job.status == WorkerJob.Status.CANCELLED:
        return job
    if job.status == WorkerJob.Status.CANCEL_REQUESTED:
        return _cancel_result_job(job, "JOB_CANCELLED")
    try:
        if job.status != WorkerJob.Status.SUCCEEDED:
            job = _locked_leased_job(job_id, worker_subject, fencing_token)
        _revalidate_job_actor(job, revalidator)
    except AuthorizationDenied:
        if job.status == WorkerJob.Status.SUCCEEDED:
            raise conflict("AUTHORIZATION_REVOKED", "Quyền đã bị thu hồi.")
        return _cancel_result_job(job, "AUTHORIZATION_REVOKED")
    if job.status == WorkerJob.Status.SUCCEEDED:
        if result_hash and job.result_hash == result_hash and job.result_ref == result_ref:
            return job
        raise conflict("RESULT_ALREADY_COMMITTED", "Job đã có kết quả khác.")
    job.status = WorkerJob.Status.SUCCEEDED
    job.progress_percent = 100
    job.result_ref = result_ref or ""
    job.result_hash = result_hash or ""
    job.lease_expires_at = None
    job.version += 1
    job.save(update_fields=["status", "progress_percent", "result_ref",
                            "result_hash", "lease_expires_at", "version",
                            "updated_at"])
    JobAttempt.objects.filter(job=job, attempt_no=job.attempt_no).update(
        status=WorkerJob.Status.SUCCEEDED, finished_at=timezone.now())
    return job


def _cancel_result_job(job, error_code):
    job.status = WorkerJob.Status.CANCELLED
    job.error_code = error_code
    job.lease_expires_at = None
    job.version += 1
    job.save(update_fields=["status", "error_code", "lease_expires_at",
                            "version", "updated_at"])
    JobAttempt.objects.filter(job=job, attempt_no=job.attempt_no).update(
        status=job.status, error_code=error_code, finished_at=timezone.now())
    return job


@transaction.atomic
def expire_stale_job_leases(now=None) -> int:
    """Lease hết hạn: RUNNING quay lại QUEUED để reassign, hủy thì CANCELLED."""
    moment = now or timezone.now()
    stale = WorkerJob.objects.select_for_update().filter(
        status__in=[WorkerJob.Status.RUNNING,
                    WorkerJob.Status.CANCEL_REQUESTED],
        lease_expires_at__lte=moment)
    count = 0
    for job in stale:
        job.status = (WorkerJob.Status.CANCELLED
                      if job.status == WorkerJob.Status.CANCEL_REQUESTED
                      else WorkerJob.Status.QUEUED)
        job.leased_by_worker = ""
        job.lease_expires_at = None
        job.error_code = "LEASE_EXPIRED" if job.status == WorkerJob.Status.QUEUED \
            else job.error_code
        job.version += 1
        job.save(update_fields=["status", "leased_by_worker",
                                "lease_expires_at", "error_code", "version",
                                "updated_at"])
        count += 1
    return count
