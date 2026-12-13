"""Test nguồn inference_runtime (NOT RUN): test double có nhãn, cloud thiếu key."""
from django.test import SimpleTestCase

from apps.inference_runtime.providers import (CloudLlmProvider, EchoLlmTestDouble,
                                              HashEmbeddingTestDouble,
                                              ProviderNotConfigured)


class ProviderTests(SimpleTestCase):
    def test_hash_embedding_dimension_bge_m3_baseline(self):
        vectors = HashEmbeddingTestDouble().embed(["thuế VAT"])
        self.assertEqual(len(vectors[0]), 1024)

    def test_echo_double_is_labelled(self):
        self.assertIn("TEST DOUBLE", EchoLlmTestDouble().complete("s", "q"))

    def test_cloud_without_key_refuses(self):
        with self.assertRaises(ProviderNotConfigured):
            CloudLlmProvider("", "", "model").complete("s", "q")


class AvailabilityTests(SimpleTestCase):
    """DEC-16.1: không suy SLEEPING từ mất kết nối; BUSY khi hết slot."""

    def _derive(self, **overrides):
        from datetime import datetime, timedelta, timezone as dt_timezone

        from apps.inference_runtime.availability import derive_availability

        now = datetime(2026, 12, 13, tzinfo=dt_timezone.utc)
        args = {"desired_state": "RUNNING", "desired_evidence": False,
                "last_heartbeat_at": now, "now": now,
                "stale_after_seconds": 90, "worker_health": "HEALTHY",
                "model_readiness": "READY", "capacity_total": 1,
                "capacity_in_use": 0, "model_revision": "qwen3-4b@r1",
                "supported_tasks": ["GENERATE"]}
        args.update(overrides)
        if "age_seconds" in args:
            args["last_heartbeat_at"] = now - timedelta(
                seconds=args.pop("age_seconds"))
        return derive_availability(**args)

    def test_ready_busy_starting_degraded(self):
        self.assertEqual(self._derive().status, "READY")
        self.assertEqual(self._derive(capacity_in_use=1).status, "BUSY")
        self.assertEqual(self._derive(model_readiness="LOADING").status,
                         "STARTING")
        self.assertEqual(self._derive(worker_health="DEGRADED").status,
                         "DEGRADED")

    def test_disconnect_is_offline_never_sleeping(self):
        self.assertEqual(self._derive(age_seconds=3600).status, "OFFLINE")
        # Tự khai SLEEPING không bằng chứng cũng không thành SLEEPING.
        view = self._derive(desired_state="SLEEPING", desired_evidence=False,
                            age_seconds=3600)
        self.assertEqual(view.status, "OFFLINE")

    def test_sleeping_and_maintenance_need_evidence(self):
        self.assertEqual(self._derive(desired_state="SLEEPING",
                                      desired_evidence=True,
                                      age_seconds=3600).status, "SLEEPING")
        self.assertEqual(self._derive(desired_state="MAINTENANCE",
                                      desired_evidence=True).status,
                         "MAINTENANCE")

    def test_aggregate_priority(self):
        from apps.inference_runtime.availability import aggregate_availability

        self.assertEqual(aggregate_availability([]), "OFFLINE")
        self.assertEqual(aggregate_availability(
            [self._derive(age_seconds=3600), self._derive()]), "READY")
