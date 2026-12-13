"""Test nguồn job_management (NOT RUN): lease fencing, reassign, dedupe kết quả."""
from datetime import timedelta

from django.test import TestCase
from django.utils import timezone

from apps.common.authorization import AuthorizationDenied, AuthorizationUnavailable
from apps.common.errors import MachineServiceError
from apps.job_management.models import WorkerJob
from apps.job_management.services import (claim_next_job, commit_job_result,
                                          create_job, expire_stale_job_leases,
                                          heartbeat_job)


def _allow(job):
    """Revalidator test double: quyền actor gốc còn hiệu lực."""
    return None


class JobLeaseTests(TestCase):
    def test_claim_fencing_rejects_late_stale_completion(self):
        job = create_job("ai_orchestration", "AI_GPU", "r1", merchant_id="m1",
                         requested_by_subject="u1")
        claimed = claim_next_job("worker-a", revalidator=_allow)
        self.assertEqual(claimed.id, job.id)
        first_token = claimed.fencing_token
        # Lease hết hạn -> worker khác claim lại, token tăng.
        WorkerJob.objects.filter(id=job.id).update(
            lease_expires_at=timezone.now() - timedelta(seconds=1))
        reclaimed = claim_next_job("worker-b", revalidator=_allow)
        self.assertGreater(reclaimed.fencing_token, first_token)
        with self.assertRaises(MachineServiceError) as raised:
            commit_job_result(job.id, "worker-a", first_token, "ref", "hash-a")
        self.assertEqual(raised.exception.code, "STALE_FENCING_TOKEN")

    def test_commit_result_idempotent_same_hash(self):
        job = create_job("ai_orchestration", "AI_GPU", "r2", merchant_id="m1",
                         requested_by_subject="u1")
        claimed = claim_next_job("worker-a", revalidator=_allow)
        done = commit_job_result(job.id, "worker-a", claimed.fencing_token,
                                 "ref-1", "hash-1", revalidator=_allow)
        again = commit_job_result(job.id, "worker-a", claimed.fencing_token,
                                  "ref-1", "hash-1", revalidator=_allow)
        self.assertEqual(done.id, again.id)
        with self.assertRaises(MachineServiceError) as raised:
            commit_job_result(job.id, "worker-b", claimed.fencing_token,
                              "ref-1", "hash-1", revalidator=_allow)
        self.assertEqual(raised.exception.code, "STALE_FENCING_TOKEN")
        with self.assertRaises(MachineServiceError):
            commit_job_result(job.id, "worker-a", claimed.fencing_token,
                              "ref-2", "hash-2", revalidator=_allow)

    def test_revoked_actor_job_cancelled_unavailable_not_claimed(self):
        create_job("ai_orchestration", "AI_GPU", "r3", merchant_id="m1",
                   requested_by_subject="u-revoked")

        def deny(job):
            raise AuthorizationDenied("revoked")

        self.assertIsNone(claim_next_job("worker-a", revalidator=deny))
        self.assertEqual(WorkerJob.objects.get(resource_id="r3").status,
                         WorkerJob.Status.CANCELLED)

        create_job("ai_orchestration", "AI_GPU", "r4", merchant_id="m1",
                   requested_by_subject="u1")

        def down(job):
            raise AuthorizationUnavailable("outage")

        with self.assertRaises(AuthorizationUnavailable):
            claim_next_job("worker-a", revalidator=down)
        self.assertEqual(WorkerJob.objects.get(resource_id="r4").status,
                         WorkerJob.Status.QUEUED)

    def test_expire_stale_lease_requeues_and_heartbeat_renews(self):
        job = create_job("ai_orchestration", "AI_CPU", "r5")
        claimed = claim_next_job("worker-a", revalidator=_allow)
        result = heartbeat_job(job.id, "worker-a", claimed.fencing_token)
        self.assertFalse(result["cancelRequested"])
        WorkerJob.objects.filter(id=job.id).update(
            lease_expires_at=timezone.now() - timedelta(seconds=1))
        self.assertEqual(expire_stale_job_leases(), 1)
        self.assertEqual(WorkerJob.objects.get(id=job.id).status,
                         WorkerJob.Status.QUEUED)
