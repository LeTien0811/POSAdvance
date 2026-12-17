"""Test nguồn Common (NOT RUN): fail-closed và phạm vi tenant."""
from django.test import SimpleTestCase

from apps.common.authorization import (AuthorizationDenied, DenyAllCoreAuthorizationClient,
                                       VerifiedContext, scope_allows)
from apps.common.text import chunk_text


def make_context(group="g1", merchant="m1", store="s1"):
    return VerifiedContext(subject="u1", group_id=group, merchant_id=merchant,
                           store_id=store, permissions=frozenset({"machine.ai.request.create"}))


class AuthorizationTests(SimpleTestCase):
    def test_deny_all_fails_closed(self):
        # Chưa cấu hình Core là unavailable (503), không phải deny (403).
        from apps.common.authorization import AuthorizationUnavailable

        with self.assertRaises(AuthorizationUnavailable):
            DenyAllCoreAuthorizationClient().verify("token", "machine.ai.request.create")

    def test_group_does_not_imply_every_merchant(self):
        # Group chứa merchant khác không tự cho phép truy xuất merchant đó.
        self.assertFalse(scope_allows(make_context(), "g1", "m2", None))
        self.assertTrue(scope_allows(make_context(), "g1", "m1", None))

    def test_store_scope_is_checked_with_matching_merchant(self):
        self.assertFalse(scope_allows(make_context(), "g1", "m1", "s2"))
        self.assertTrue(scope_allows(make_context(), "g1", "m1", "s1"))
        self.assertTrue(scope_allows(make_context(store=None), "g1", "m1", "s2"))
        self.assertFalse(scope_allows(make_context(store=None), "g2", "m1", "s2"))

    def test_chunk_offsets_traceable(self):
        chunks = chunk_text("a" * 2500, max_chars=1200, overlap=200)
        self.assertEqual([c.ordinal for c in chunks], [0, 1, 2])
        self.assertLess(chunks[1].char_start, chunks[0].char_end)


class RevalidationAndWorkerIdentityTests(SimpleTestCase):
    """DEC-15: deny 403 khác unavailable 503; worker identity allowlist."""

    def test_deny_all_is_unavailable_not_denied(self):
        from apps.common.authorization import AuthorizationUnavailable

        with self.assertRaises(AuthorizationUnavailable):
            DenyAllCoreAuthorizationClient().verify_for_actor(
                "u1", "machine.ai.request.execute")

    def test_revalidate_denied_vs_unavailable(self):
        from apps.common.authorization import (AuthorizationUnavailable,
                                               revalidate_actor_permission)

        class DenyClient:
            def verify_for_actor(self, *args, **kwargs):
                raise AuthorizationDenied("revoked")

        class DownClient:
            def verify_for_actor(self, *args, **kwargs):
                raise AuthorizationUnavailable("outage")

        with self.assertRaises(AuthorizationDenied):
            revalidate_actor_permission("u1", "machine.ai.request.execute",
                                        client=DenyClient())
        with self.assertRaises(AuthorizationUnavailable):
            revalidate_actor_permission("u1", "machine.ai.request.execute",
                                        client=DownClient())

    def test_revalidate_scope_change_is_denied(self):
        from apps.common.authorization import revalidate_actor_permission

        class ScopeClient:
            def verify_for_actor(self, *args, **kwargs):
                return VerifiedContext(
                    subject="u1", merchant_id="m-other",
                    permissions=frozenset({"machine.ai.request.execute"}))

        with self.assertRaises(AuthorizationDenied):
            revalidate_actor_permission("u1", "machine.ai.request.execute",
                                        merchant_id="m1", client=ScopeClient())

    def test_worker_identity_requires_allowlist(self):
        from types import SimpleNamespace

        from django.test import override_settings

        from apps.common.authorization import require_worker_identity
        from apps.common.errors import MachineServiceError

        request = SimpleNamespace(user=SimpleNamespace(
            subject="worker-1", claims={"azp": "machine-worker",
                                        "scope": "machine.worker.claim"}))
        with override_settings(WORKER_SERVICE_IDENTITIES={}):
            with self.assertRaises(MachineServiceError) as raised:
                require_worker_identity(request, "machine.worker.claim")
            self.assertEqual(raised.exception.http_status, 503)
        with override_settings(WORKER_SERVICE_IDENTITIES={"machine-worker": "worker-1"}):
            identity = require_worker_identity(request, "machine.worker.claim")
            self.assertEqual(identity.subject, "worker-1")
            with self.assertRaises(MachineServiceError) as raised:
                require_worker_identity(request, "machine.worker.result")
            self.assertEqual(raised.exception.http_status, 403)
            request.user.subject = "human-on-the-same-client"
            with self.assertRaises(MachineServiceError) as raised:
                require_worker_identity(request, "machine.worker.claim")
            self.assertEqual(raised.exception.http_status, 403)


class EventContractTests(SimpleTestCase):
    """DEC-16: envelope version/dedupe key, cấm token/prompt, retry/DLQ."""

    def test_envelope_roundtrip_and_forbidden_keys(self):
        from apps.common.events import (EventContractError,
                                        build_event_envelope,
                                        should_dead_letter,
                                        validate_event_envelope)

        envelope = build_event_envelope("e1", "AI_REQUEST_ACCEPTED", "r1", 1,
                                        {"requestId": "r1"})
        self.assertEqual(validate_event_envelope(envelope)["eventId"], "e1")
        with self.assertRaises(EventContractError):
            build_event_envelope("e2", "X", "r1", 1, {"prompt": "bí mật"})
        with self.assertRaises(EventContractError):
            validate_event_envelope({**envelope, "schemaVersion": 99})
        self.assertTrue(should_dead_letter(8, 8))
        self.assertFalse(should_dead_letter(2, 8))


class BusinessFactsTests(SimpleTestCase):
    """DEC-20: thiếu dữ liệu là MISSING, không bao giờ thành 0."""

    def test_missing_fact_is_not_zero(self):
        from apps.common.business_facts import normalize_business_facts

        facts = normalize_business_facts(
            {"merchantId": "m1", "facts": [
                {"key": "revenue", "value": "1500000", "currency": "VND",
                 "asOf": "2026-12-12", "source": "core.reporting"}]},
            ["revenue", "cost"], "m1")
        self.assertEqual(facts[0].value, "1500000")
        self.assertTrue(facts[1].is_missing)
        self.assertIsNone(facts[1].to_payload()["value"])

    def test_business_facts_reject_wrong_store_even_in_same_merchant(self):
        from apps.common.business_facts import normalize_business_facts
        from apps.common.errors import MachineServiceError

        with self.assertRaises(MachineServiceError):
            normalize_business_facts(
                {"merchantId": "m1", "groupId": "g1", "storeId": "s2", "facts": []},
                ["revenue"], "m1", "g1", "s1")

    def test_wrong_scope_and_missing_provenance_fail_closed(self):
        from apps.common.business_facts import normalize_business_facts
        from apps.common.errors import MachineServiceError

        with self.assertRaises(MachineServiceError):
            normalize_business_facts({"merchantId": "m2", "facts": []},
                                     ["revenue"], "m1")
        with self.assertRaises(MachineServiceError):
            normalize_business_facts(
                {"merchantId": "m1", "facts": [
                    {"key": "revenue", "value": "1"}]}, ["revenue"], "m1")


class ChatBoundaryRegressionTests(SimpleTestCase):
    def test_core_malformed_response_is_unavailable(self):
        from apps.common.authorization import _parse_context, AuthorizationUnavailable
        for body in ([], {"subject": "u1", "permissions": "machine.ai.request.create"},
                     {"subject": "u1", "permissions": [], "isSystemActor": "false"}):
            with self.subTest(body=body), self.assertRaises(AuthorizationUnavailable):
                _parse_context(body)

    def test_kafka_flush_without_ack_is_failure(self):
        from unittest.mock import MagicMock
        from apps.common.events import KafkaEventPublisher, PublisherNotConfigured
        publisher = KafkaEventPublisher("fixture")
        publisher._producer = MagicMock()
        publisher._producer.flush.return_value = 0
        with self.assertRaises(PublisherNotConfigured):
            publisher.publish("fixture", "evt1", {"fixture": True})

    def test_kafka_ack_success(self):
        from unittest.mock import MagicMock
        from apps.common.events import KafkaEventPublisher
        publisher = KafkaEventPublisher("fixture")
        publisher._producer = MagicMock()
        publisher._producer.produce.side_effect = lambda *args, **kwargs: kwargs["callback"](None, None)
        publisher._producer.flush.return_value = 0
        publisher.publish("fixture", "evt1", {"fixture": True})
