"""Test nguồn legal_knowledge (NOT RUN): KR-01/KR-02, as-of, index, GET scope."""
from datetime import date
from unittest.mock import patch

from django.test import TestCase
from rest_framework.test import APIRequestFactory, force_authenticate

from apps.common.authentication import KeycloakPrincipal
from apps.common.authorization import VerifiedContext
from apps.common.errors import MachineServiceError
from apps.legal_knowledge import views
from apps.legal_knowledge.corpus_review import revision_chunk_digest
from apps.legal_knowledge.models import (LegalChunk, LegalDocument,
                                         LegalDocumentRevision,
                                         LegalIndexRelease)
from apps.legal_knowledge.parser import parse_legal_structure
from apps.legal_knowledge.services import (activate_index_release,
                                           build_index_release,
                                           create_knowledge_unit,
                                           create_legal_document,
                                           create_relation,
                                           published_chunks_as_of,
                                           published_knowledge_units_as_of,
                                           review_knowledge_unit,
                                           review_legal_revision,
                                           review_relation,
                                           rollback_index_release)

SAMPLE = (
    "Quốc hiệu\n"
    "Điều 5. Thuế suất\n"
    "1. Thuế suất phổ thông là 10%.\n"
    "a) Trường hợp đặc biệt.\n"
    "2. Bảng thuế:\n"
    "| Mặt hàng | Thuế suất |\n"
    "| A | 5% |\n"
    "Điều 6. Hiệu lực\n"
    "1. Có hiệu lực từ ngày ký.\n"
)


def _published_document(merchant_id="", effective_from=date(2026, 1, 1),
                        effective_to=date(2027, 1, 1), number="01/2026"):
    """Nạp văn bản rồi APPROVE + PUBLISH bởi người khác người tạo."""
    revision = create_legal_document(
        "creator", "Luật thuế", "LAW", "Quốc hội", number, "",
        SAMPLE.encode(), "text/plain", "luat.txt",
        effective_from, effective_to, merchant_id=merchant_id)
    review_legal_revision("reviewer", revision.document_id, revision.id,
                          "APPROVE", "", expected_chunk_digest=revision_chunk_digest(revision))
    _embed_all(revision)
    review_legal_revision("publisher", revision.document_id, revision.id,
                          "PUBLISH", "")
    revision.refresh_from_db()
    return revision


def _embed_all(revision, model="bge-m3"):
    """Gắn embedding giả lập dữ liệu worker đã ghi (chỉ fixture test)."""
    LegalChunk.objects.filter(revision=revision).update(
        dense_embedding=[0.0] * 1024, embedding_model=model)



def _authed(factory, path):
    """Request có danh tính JWT đã xác minh như production."""
    request = factory.get(path)
    force_authenticate(request, user=KeycloakPrincipal(
        subject="tester", claims={}, bearer_token="test-token"))
    return request

class ParserTests(TestCase):
    def test_parser_preserves_structure_and_spans(self):
        sections = parse_legal_structure(SAMPLE)
        kinds = [s.section_kind for s in sections]
        self.assertIn("ARTICLE", kinds)
        self.assertIn("CLAUSE", kinds)
        self.assertIn("POINT", kinds)
        self.assertIn("TABLE", kinds)
        for section in sections:
            # Nguyên văn: lát cắt đúng span của bản gốc.
            self.assertEqual(
                SAMPLE[section.char_start:section.char_end],
                section.verbatim_text)
        labels = [s.citation_label for s in sections]
        self.assertIn("Điều 5 khoản 1", labels)


class PublishedGateTests(TestCase):
    def test_no_active_index_release_returns_nothing(self):
        document = LegalDocument.objects.create(
            title="Luật thuế", document_type="LAW", document_number="01/2026")
        LegalDocumentRevision.objects.create(
            document=document, revision_no=1, source_sha256="a" * 64,
            created_by_subject="creator",
            review_status=LegalDocumentRevision.ReviewStatus.PUBLISHED)
        # Chưa kích hoạt index release (MCS-32) thì không chunk nào vào RAG.
        self.assertEqual(published_chunks_as_of(None).count(), 0)

    def test_creator_cannot_self_approve_or_publish(self):
        revision = create_legal_document(
            "creator", "Luật thuế", "LAW", "", "02/2026", "",
            SAMPLE.encode(), "text/plain", "luat.txt", None, None)
        with self.assertRaises(MachineServiceError) as raised:
            review_legal_revision("creator", revision.document_id,
                                  revision.id, "APPROVE", "")
        self.assertEqual(raised.exception.code, "FOUR_EYES_VIOLATION")
        # PUBLISH thẳng từ PENDING_REVIEW bị chặn: APPROVE != PUBLISH.
        with self.assertRaises(MachineServiceError) as raised:
            review_legal_revision("reviewer", revision.document_id,
                                  revision.id, "PUBLISH", "")
        self.assertEqual(raised.exception.code, "INVALID_REVIEW_STATE")

    def test_draft_and_approved_excluded_from_retrieval(self):
        revision = create_legal_document(
            "creator", "Luật thuế", "LAW", "", "03/2026", "",
            SAMPLE.encode(), "text/plain", "luat.txt",
            date(2026, 1, 1), None)
        # Trước khi duyệt chưa có vector và không xuất hiện trong index.
        release = build_index_release("builder", "bge-m3")
        self.assertEqual(release.chunk_count, 0)
        review_legal_revision("reviewer", revision.document_id,
                              revision.id, "APPROVE", "",
                              expected_chunk_digest=revision_chunk_digest(revision))
        _embed_all(revision)
        release = build_index_release("builder", "bge-m3")
        self.assertEqual(release.chunk_count, 0)  # APPROVED vẫn chưa publish.

    def test_as_of_half_open_and_scope(self):
        revision = _published_document()
        _embed_all(revision)
        release = build_index_release("builder", "bge-m3")
        activate_index_release("activator", release.id, None)
        self.assertGreater(
            published_chunks_as_of(date(2026, 6, 1)).count(), 0)
        # Trước hiệu lực và tại effective_to (nửa mở) đều bị loại.
        self.assertEqual(published_chunks_as_of(date(2025, 12, 31)).count(), 0)
        self.assertEqual(published_chunks_as_of(date(2027, 1, 1)).count(), 0)

    def test_merchant_document_not_in_system_retrieval(self):
        revision = _published_document(merchant_id="merchant-1", number="11/2026")
        _embed_all(revision)
        release = build_index_release("builder", "bge-m3")
        activate_index_release("activator", release.id, None)
        self.assertEqual(published_chunks_as_of(date(2026, 6, 1)).count(), 0)
        self.assertGreater(published_chunks_as_of(
            date(2026, 6, 1), merchant_id="merchant-1").count(), 0)
        self.assertEqual(published_chunks_as_of(
            date(2026, 6, 1), merchant_id="merchant-2").count(), 0)

    def test_index_publish_rollback_keeps_membership(self):
        revision = _published_document()
        _embed_all(revision)
        first = build_index_release("builder", "bge-m3")
        activate_index_release("activator", first.id, None)
        count_first = published_chunks_as_of(date(2026, 6, 1)).count()
        # Build STAGING mới không cướp chunk của release ACTIVE.
        second = build_index_release("builder", "bge-m3")
        self.assertEqual(published_chunks_as_of(date(2026, 6, 1)).count(),
                         count_first)
        activate_index_release("activator", second.id, first.id)
        self.assertEqual(
            LegalIndexRelease.objects.get(id=first.id).status, "RETIRED")
        rolled = rollback_index_release("activator", second.id)
        self.assertEqual(rolled.id, first.id)
        self.assertEqual(published_chunks_as_of(date(2026, 6, 1)).count(),
                         count_first)

    def test_relation_review_four_eyes_and_repeal_as_of(self):
        old = _published_document()
        new = _published_document(number="09/2026")
        relation = create_relation(
            "creator", old.document_id, new.id, old.id, "REPEALS",
            date(2026, 7, 1), None)
        with self.assertRaises(MachineServiceError) as raised:
            review_relation("creator", old.document_id, relation.id, "PUBLISH")
        self.assertEqual(raised.exception.code, "FOUR_EYES_VIOLATION")
        review_relation("reviewer", old.document_id, relation.id, "PUBLISH")
        _embed_all(old)
        release = build_index_release("builder", "bge-m3")
        activate_index_release("activator", release.id, None)
        # Trước ngày bãi bỏ vẫn thấy, từ ngày bãi bỏ bị loại khỏi as-of.
        self.assertGreater(published_chunks_as_of(date(2026, 6, 1)).count(), 0)
        self.assertEqual(published_chunks_as_of(date(2026, 7, 1)).count(), 0)

    def test_knowledge_unit_draft_excluded_until_published(self):
        revision = _published_document()
        section = revision.sections.first()
        unit = create_knowledge_unit(
            "creator", "OBLIGATION", "Nghĩa vụ", "Định nghĩa",
            [section.id], effective_from=date(2026, 1, 1))
        self.assertEqual(published_knowledge_units_as_of(
            date(2026, 6, 1)).count(), 0)
        review_knowledge_unit("creator", unit.id, "SUBMIT")
        with self.assertRaises(MachineServiceError) as raised:
            review_knowledge_unit("creator", unit.id, "APPROVE")
        self.assertEqual(raised.exception.code, "FOUR_EYES_VIOLATION")
        review_knowledge_unit("reviewer", unit.id, "APPROVE")
        self.assertEqual(published_knowledge_units_as_of(
            date(2026, 6, 1)).count(), 0)  # APPROVED chưa PUBLISHED.
        review_knowledge_unit("publisher", unit.id, "PUBLISH")
        self.assertEqual(published_knowledge_units_as_of(
            date(2026, 6, 1)).count(), 1)

    def test_get_list_scope_and_pagination(self):
        _published_document()
        _published_document(merchant_id="merchant-1", number="10/2026")
        factory = APIRequestFactory()
        merchant2 = VerifiedContext(
            subject="m2", merchant_id="merchant-2",
            permissions=frozenset({"machine.legal.search"}))
        with patch.object(views, "require_permission", return_value=merchant2):
            response = views.LegalDocumentListView.as_view()(
                _authed(factory, "/api/v1/legal-documents?limit=1"))
        # Merchant khác chỉ thấy văn bản hệ thống, không thấy của merchant-1.
        self.assertEqual(response.data["data"]["pagination"]["total"], 1)
        merchant1 = VerifiedContext(
            subject="m1", merchant_id="merchant-1",
            permissions=frozenset({"machine.legal.search"}))
        with patch.object(views, "require_permission", return_value=merchant1):
            response = views.LegalDocumentListView.as_view()(
                _authed(factory, "/api/v1/legal-documents?limit=1&offset=0"))
        self.assertEqual(response.data["data"]["pagination"]["total"], 2)
        self.assertTrue(response.data["data"]["pagination"]["hasNext"])
