"""Test nguồn document_workspace (NOT RUN): download scope + list scope."""
from types import SimpleNamespace

from django.test import SimpleTestCase

from apps.common.authorization import VerifiedContext
from apps.document_workspace.services import (document_scope_filters,
                                              document_visible)


def make_context(merchant="m1"):
    return VerifiedContext(subject="u1", group_id="g1", merchant_id=merchant,
                           permissions=frozenset({"machine.document.read"}))


def make_document(merchant="m1", owner="u1"):
    return SimpleNamespace(status="ACTIVE", owner_subject=owner, group_id="g1",
                           merchant_id=merchant, store_id="")


class DocumentScopeTests(SimpleTestCase):
    def test_download_scope_denies_other_tenant(self):
        # Tài liệu tenant khác không hiện để tải, kể cả cùng group.
        self.assertFalse(document_visible(make_context(), make_document("m2")))
        self.assertFalse(document_visible(make_context(),
                                          make_document(owner="u2")))
        self.assertTrue(document_visible(make_context(), make_document()))

    def test_get_list_scope_filters_before_paging(self):
        filters = document_scope_filters(make_context())
        self.assertEqual(filters["owner_subject"], "u1")
        self.assertEqual(filters["merchant_id__in"], ["", "m1"])
