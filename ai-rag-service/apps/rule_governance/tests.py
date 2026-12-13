"""Test nguồn rule_governance (NOT RUN): 4 mắt, bundle, GET scope/pagination."""
from unittest.mock import patch

from django.test import TestCase
from rest_framework.test import APIRequestFactory, force_authenticate

from apps.common.authentication import KeycloakPrincipal
from apps.common.authorization import VerifiedContext
from apps.common.errors import MachineServiceError
from apps.rule_governance import views
from apps.rule_governance.services import (activate_bundle, build_bundle,
                                           create_rule, get_active_bundle,
                                           review_rule_revision,
                                           rollback_bundle,
                                           submit_rule_revision)


def _approved_rule(key="citation.required"):
    """Tạo rule đã APPROVED bởi người khác người tạo."""
    revision = create_rule("creator", key, "CITATION", "Bắt buộc trích dẫn",
                           {"requiresSource": True}, 10, [], "khởi tạo")
    submit_rule_revision("creator", revision.definition_id, 1)
    review_rule_revision("reviewer", revision.definition_id, 1, "APPROVE", "")
    return revision



def _authed(factory, path):
    """Request có danh tính JWT đã xác minh như production."""
    request = factory.get(path)
    force_authenticate(request, user=KeycloakPrincipal(
        subject="tester", claims={}, bearer_token="test-token"))
    return request

class RuleGovernanceTests(TestCase):
    def test_creator_cannot_self_approve(self):
        revision = create_rule("creator", "citation.required", "CITATION",
                               "Bắt buộc trích dẫn", {"requiresSource": True},
                               10, [], "khởi tạo")
        submit_rule_revision("creator", revision.definition_id, 1)
        with self.assertRaises(MachineServiceError) as raised:
            review_rule_revision("creator", revision.definition_id, 1,
                                 "APPROVE", "")
        self.assertEqual(raised.exception.code, "FOUR_EYES_VIOLATION")

    def test_no_bundle_before_activation(self):
        with self.assertRaises(MachineServiceError) as raised:
            get_active_bundle("TAX_QA")
        self.assertEqual(raised.exception.code, "ACTIVE_BUNDLE_NOT_FOUND")

    def test_approved_not_in_runtime_until_bundle_activated(self):
        # APPROVE != ACTIVATE: chưa build/activate bundle thì runtime 404.
        _approved_rule()
        with self.assertRaises(MachineServiceError):
            get_active_bundle("TAX_QA")
        bundle = build_bundle("builder", "TAX_QA")
        self.assertEqual(bundle.status, "DRAFT")
        with self.assertRaises(MachineServiceError):
            get_active_bundle("TAX_QA")
        # Người build không tự kích hoạt (4 mắt).
        with self.assertRaises(MachineServiceError) as raised:
            activate_bundle("builder", bundle.id)
        self.assertEqual(raised.exception.code, "FOUR_EYES_VIOLATION")
        activate_bundle("activator", bundle.id)
        self.assertEqual(get_active_bundle("TAX_QA").id, bundle.id)

    def test_bundle_activate_and_rollback_atomic(self):
        _approved_rule()
        first = build_bundle("builder", "TAX_QA")
        activate_bundle("activator", first.id)
        second = build_bundle("builder", "TAX_QA")
        activate_bundle("activator", second.id)
        self.assertEqual(get_active_bundle("TAX_QA").id, second.id)
        rolled = rollback_bundle("activator", second.id)
        self.assertEqual(rolled.id, first.id)
        self.assertEqual(get_active_bundle("TAX_QA").id, first.id)

    def test_draft_rule_excluded_from_bundle(self):
        create_rule("creator", "draft.only", "CITATION", "Nháp",
                    {"x": 1}, 1, [], "")
        with self.assertRaises(MachineServiceError) as raised:
            build_bundle("builder", "TAX_QA")
        self.assertEqual(raised.exception.code, "ACTIVE_BUNDLE_NOT_FOUND")

    def test_get_list_scope_and_pagination(self):
        for index in range(3):
            create_rule("creator", f"rule.{index}", "CITATION", "R",
                        {"x": index}, 1, [], "")
        factory = APIRequestFactory()
        system = VerifiedContext(subject="admin", is_system_actor=True,
                                 permissions=frozenset({"machine.rule.read"}))
        with patch.object(views, "require_permission", return_value=system):
            response = views.RuleListView.as_view()(
                _authed(factory, "/api/v1/rules?limit=2&offset=0"))
        self.assertEqual(response.data["data"]["pagination"]["total"], 3)
        self.assertEqual(len(response.data["data"]["items"]), 2)
        self.assertTrue(response.data["data"]["pagination"]["hasNext"])
        # Actor tenant không thấy rule SYSTEM, kể cả total.
        merchant = VerifiedContext(
            subject="m", merchant_id="merchant-1",
            permissions=frozenset({"machine.rule.read"}))
        with patch.object(views, "require_permission", return_value=merchant):
            response = views.RuleListView.as_view()(
                _authed(factory, "/api/v1/rules"))
        self.assertEqual(response.data["data"]["pagination"]["total"], 0)
