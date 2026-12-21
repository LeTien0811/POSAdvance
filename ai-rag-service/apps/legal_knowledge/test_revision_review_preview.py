"""Legal review preview is scoped and bounded without requiring a database fixture."""
from types import SimpleNamespace
from unittest.mock import Mock, patch
from uuid import uuid4

from django.test import SimpleTestCase
from rest_framework.request import Request
from rest_framework.test import APIRequestFactory

from apps.legal_knowledge import views


class RevisionReviewPreviewTests(SimpleTestCase):
    def payload(self, system_actor, subject, preview=True):
        document_id, revision_id = uuid4(), uuid4()
        section = SimpleNamespace(
            id=uuid4(), section_kind="DOCUMENT", citation_label="Văn bản",
            heading="", ordinal=1, parent_id=None, char_start=0,
            char_end=4500, verbatim_text="a" * 4500)
        revision = SimpleNamespace(
            id=revision_id, document_id=document_id, revision_no=1,
            review_status="PENDING_REVIEW", effective_from=None, effective_to=None,
            created_by_subject="uploader", source_url="https://example.test/file.pdf",
            sections=Mock())
        revision.sections.all.return_value = [section]
        with (
            patch.object(views, "require_permission", return_value=SimpleNamespace(
                is_system_actor=system_actor, subject=subject, owner_self_review_allowed=False)),
            patch.object(views, "_get_visible_document"),
            patch.object(views.LegalDocumentRevision.objects, "filter") as revisions,
        ):
            revisions.return_value.first.return_value = revision
            response = views.LegalRevisionDetailView().get(
                Request(APIRequestFactory().get("/api/v1/legal-documents", {"preview": "review"} if preview else {})),
                document_id, revision_id)
        return response.data["data"]

    def test_returns_bounded_excerpt_and_creator_flag_for_system_only(self):
        payload = self.payload(True, "uploader")
        self.assertTrue(payload["isCurrentActorCreator"])
        self.assertEqual(payload["sourceUrl"], "https://example.test/file.pdf")
        self.assertEqual(len(payload["preview"]), 4000)
        self.assertTrue(payload["previewMayBePartial"])
        self.assertFalse(self.payload(True, "reviewer")["isCurrentActorCreator"])

    def test_merchant_does_not_get_unpublished_text_or_review_fields(self):
        payload = self.payload(False, "merchant")
        self.assertNotIn("preview", payload)
        self.assertNotIn("sourceUrl", payload)
        self.assertNotIn("isCurrentActorCreator", payload)
        self.assertEqual(payload["sections"][0]["citationLabel"], "Văn bản")

    def test_regular_system_read_does_not_include_review_preview(self):
        self.assertNotIn("preview", self.payload(True, "system-reader", preview=False))

    def test_system_uploader_can_find_their_own_chunks_without_approval_preview(self):
        payload = self.payload(True, "uploader", preview=False)
        self.assertTrue(payload["isCurrentActorCreator"])
        self.assertNotIn("preview", payload)
        self.assertNotIn("sourceUrl", payload)
