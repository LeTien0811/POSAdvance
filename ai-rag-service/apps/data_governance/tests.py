"""Test nguồn data_governance (NOT RUN): approve/activate, GET scope/pagination."""
from unittest.mock import patch

from django.test import TestCase
from rest_framework.test import APIRequestFactory, force_authenticate

from apps.common.authentication import KeycloakPrincipal
from apps.common.authorization import VerifiedContext
from apps.common.errors import MachineServiceError
from apps.data_governance import views
from apps.data_governance.services import (activate_policy_revision,
                                           approve_policy_revision,
                                           create_policy_revision)



def _authed(factory, path):
    """Request có danh tính JWT đã xác minh như production."""
    request = factory.get(path)
    force_authenticate(request, user=KeycloakPrincipal(
        subject="tester", claims={}, bearer_token="test-token"))
    return request

class DataPolicyLifecycleTests(TestCase):
    def test_creator_cannot_self_approve_or_activate(self):
        revision = create_policy_revision(
            "creator", "retention.chat", "SYSTEM", "", 365, {}, "khởi tạo")
        with self.assertRaises(MachineServiceError) as raised:
            approve_policy_revision("creator", revision.policy_id, 1)
        self.assertEqual(raised.exception.code, "FOUR_EYES_VIOLATION")
        # Activate thẳng từ DRAFT bị chặn: APPROVE != ACTIVATE.
        with self.assertRaises(MachineServiceError) as raised:
            activate_policy_revision("reviewer", revision.policy_id, 1)
        self.assertEqual(raised.exception.code, "INVALID_REVIEW_STATE")

    def test_approve_then_activate_retires_previous(self):
        first = create_policy_revision(
            "creator", "retention.chat", "SYSTEM", "", 365, {}, "")
        approve_policy_revision("reviewer", first.policy_id, 1)
        activate_policy_revision("activator", first.policy_id, 1)
        second = create_policy_revision(
            "creator", "retention.chat", "SYSTEM", "", 180, {}, "")
        approve_policy_revision("reviewer", second.policy_id, 2)
        # APPROVED chưa ACTIVE: bản cũ vẫn đang áp dụng.
        first.refresh_from_db()
        self.assertEqual(first.status, "ACTIVE")
        activate_policy_revision("activator", second.policy_id, 2)
        first.refresh_from_db()
        second.refresh_from_db()
        self.assertEqual(first.status, "RETIRED")
        self.assertEqual(second.status, "ACTIVE")

    def test_scope_validation(self):
        with self.assertRaises(MachineServiceError):
            create_policy_revision("creator", "k", "MERCHANT", "", 1, {}, "")
        with self.assertRaises(MachineServiceError):
            create_policy_revision("creator", "k", "SYSTEM", "m1", 1, {}, "")

    def test_get_list_scope_and_pagination(self):
        create_policy_revision("creator", "retention.chat", "SYSTEM", "",
                               365, {}, "")
        create_policy_revision("creator", "retention.doc", "MERCHANT",
                               "merchant-1", 90, {}, "")
        create_policy_revision("creator", "retention.doc", "MERCHANT",
                               "merchant-2", 90, {}, "")
        factory = APIRequestFactory()
        merchant1 = VerifiedContext(
            subject="m1", merchant_id="merchant-1",
            permissions=frozenset({"machine.data_policy.manage"}))
        with patch.object(views, "require_permission", return_value=merchant1):
            response = views.DataPolicyListView.as_view()(
                _authed(factory, "/api/v1/data-policies?limit=1"))
        # Chỉ policy của merchant-1; SYSTEM và merchant-2 không lộ cả total.
        self.assertEqual(response.data["data"]["pagination"]["total"], 1)
        system = VerifiedContext(
            subject="admin", is_system_actor=True,
            permissions=frozenset({"machine.data_policy.manage"}))
        with patch.object(views, "require_permission", return_value=system):
            response = views.DataPolicyListView.as_view()(
                _authed(factory, "/api/v1/data-policies?limit=1&offset=0"))
        self.assertEqual(response.data["data"]["pagination"]["total"], 1)
        self.assertEqual(len(response.data["data"]["items"]), 1)
