"""Gates of the source -> chunk review -> pre-publication embedding workflow."""
from hashlib import sha256
from types import SimpleNamespace
from unittest.mock import Mock, patch
from uuid import uuid4

from django.test import SimpleTestCase
from rest_framework.request import Request
from rest_framework.test import APIRequestFactory

from apps.common.authorization import VerifiedContext
from apps.common.errors import MachineServiceError
from apps.legal_knowledge import services, views
from apps.legal_knowledge.corpus_review import revision_chunk_digest, review_embedding_status


class ChunkReviewFlowTests(SimpleTestCase):
    def fixture(self, status="PENDING_REVIEW"):
        revision = SimpleNamespace(
            id=uuid4(), source_sha256="a" * 64, source_url="https://example.invalid/doc",
            effective_from=None, effective_to=None, created_by_subject="uploader",
            review_status=status, save=Mock(), chunks=Mock(), reviews=Mock())
        self.rows = [(uuid4(), 0, uuid4(), 0, 5, sha256(b"abcde").hexdigest(),
                      "abcde", "Điều 1", 1)]
        revision.chunks.order_by.return_value.values_list.return_value.iterator.side_effect = lambda: iter(self.rows)
        revision.reviews.filter.return_value.order_by.return_value.values_list.return_value.first.return_value = None
        return revision

    def confirm(self, revision, decision, expected=None):
        with (patch.object(services.LegalDocumentRevision.objects, "select_for_update") as locked,
              patch.object(services.LegalReview.objects, "create", return_value=Mock()) as written,
              patch.object(services, "record_audit")):
            locked.return_value.filter.return_value.first.return_value = revision
            services.review_legal_revision.__wrapped__(
                "reviewer", uuid4(), revision.id, decision, "", expected_chunk_digest=expected)
        return written

    def test_digest_is_stable_but_changes_for_different_source_or_chunk(self):
        revision = self.fixture()
        begin = revision_chunk_digest(revision)
        self.assertEqual(begin, revision_chunk_digest(revision))
        self.rows[0] = (*self.rows[0][:-3], "zzzzz", "Điều 1", 1)
        self.assertIsNone(revision_chunk_digest(revision))  # Text hash cũ không được tin khi nội dung đổi.
        self.rows[0] = (*self.rows[0][:5], sha256(b"zzzzz").hexdigest(), "zzzzz", "Điều 2", 2)
        self.assertNotEqual(begin, revision_chunk_digest(revision))
        self.assertEqual(review_embedding_status(revision), "NOT_APPROVED")

    def test_approval_requires_exact_read_snapshot(self):
        revision = self.fixture()
        with self.assertRaises(MachineServiceError) as missing:
            self.confirm(revision, "APPROVE")
        self.assertEqual(missing.exception.code, "CHUNK_REVIEW_REQUIRED")
        with self.assertRaises(MachineServiceError) as stale:
            self.confirm(revision, "APPROVE", "1" * 64)
        self.assertEqual(stale.exception.code, "CHUNK_REVIEW_CHANGED")
        digest = revision_chunk_digest(revision)
        written = self.confirm(revision, "APPROVE", digest)
        self.assertEqual(written.call_args.kwargs["chunk_digest"], digest)
        self.assertEqual(revision.review_status, "APPROVED")

    def test_publication_waits_for_complete_embedding_of_approved_digest(self):
        revision = self.fixture("APPROVED")
        approved = revision.reviews.filter.return_value.order_by.return_value.values_list.return_value.first
        approved.return_value = revision_chunk_digest(revision)
        missing = revision.chunks.exclude.return_value.exists
        missing.return_value = True
        self.assertEqual(review_embedding_status(revision), "PENDING")
        with self.assertRaises(MachineServiceError) as blocked:
            self.confirm(revision, "PUBLISH")
        self.assertEqual(blocked.exception.code, "LEGAL_EMBEDDINGS_PENDING")
        self.assertEqual(revision.review_status, "APPROVED")
        missing.return_value = False
        self.assertEqual(review_embedding_status(revision), "READY")
        self.confirm(revision, "PUBLISH")
        self.assertEqual(revision.review_status, "PUBLISHED")
        self.assertIsNotNone(revision.published_at)

    def test_chunks_endpoint_is_scoped_and_page_includes_digest(self):
        revision = self.fixture()
        docid = uuid4()
        subject = VerifiedContext(subject="reviewer", is_system_actor=True)
        request = Request(APIRequestFactory().get("/api/v1/legal-documents/qa", {"offset": 15, "limit": 15}))
        with (patch.object(views, "require_permission", return_value=subject) as permissions,
              patch.object(views, "_get_visible_document") as visible,
              patch.object(views.LegalDocumentRevision.objects, "filter") as records,
              patch.object(views, "_paginate", return_value={
                  "items": [], "pagination": {"offset": 15, "limit": 15, "total": 15, "hasNext": False}})):
            records.return_value.first.return_value = revision
            result = views.LegalRevisionChunkListView().get(request, docid, revision.id).data["data"]
        visible.assert_called_once_with(subject, docid)
        self.assertEqual([call.args[1] for call in permissions.call_args_list],
                         ["machine.legal.search", "machine.legal.approve"])
        self.assertEqual(result["embeddingStatus"], "NOT_APPROVED")
        self.assertEqual(result["chunkDigest"], revision_chunk_digest(revision))
        self.assertEqual(result["pagination"]["offset"], 15)
