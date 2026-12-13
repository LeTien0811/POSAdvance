"""Test nguồn membership_projection (NOT RUN): replay/version guard."""
from django.test import TestCase

from apps.membership_projection.services import apply_membership_event


class ProjectionTests(TestCase):
    def test_stale_event_does_not_reactivate_revoked(self):
        apply_membership_event("MERCHANT", {
            "eventId": "e2", "membershipId": "mm1", "userId": "u1",
            "merchantId": "m1", "status": "REVOKED", "sourceVersion": 2})
        result = apply_membership_event("MERCHANT", {
            "eventId": "e1", "membershipId": "mm1", "userId": "u1",
            "merchantId": "m1", "status": "ACTIVE", "sourceVersion": 1})
        self.assertFalse(result["applied"])
        self.assertEqual(result["reason"], "STALE_VERSION")

    def test_duplicate_event_is_noop(self):
        event = {"eventId": "e9", "membershipId": "mm2", "userId": "u2",
                 "merchantId": "m1", "status": "ACTIVE", "sourceVersion": 1}
        self.assertTrue(apply_membership_event("MERCHANT", event)["applied"])
        self.assertFalse(apply_membership_event("MERCHANT", event)["applied"])
