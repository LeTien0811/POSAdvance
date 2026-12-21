from datetime import date
from unittest.mock import patch

from django.db import connection
from django.test import TestCase, override_settings

from apps.common.errors import MachineServiceError
from . import tax_rag
from .corpus_review import revision_chunk_digest
from .models import LegalDocumentRevision, LegalIndexRelease
from .services import activate_index_release, build_index_release, create_legal_document, review_legal_revision

QUOTE = "Thuế giá trị gia tăng là thuế tính trên giá trị tăng thêm."
TEXT = f"Điều 2. Quy định thuế\n{QUOTE}\n"
AS_OF = date(2026, 7, 10)
VECTOR = [1.0] + [0.0] * 1023


@override_settings(TAX_RAG_RUNTIME_ENABLED=True, EMBEDDING_PROVIDER="ollama", EMBEDDING_DIMENSIONS=1024,
                   EMBEDDING_MODEL="bge-m3", LLM_PROVIDER="ollama", LLM_MODEL="qwen2.5:3b",
                   OLLAMA_BASE_URL="http://127.0.0.1:11434")
class TaxRagPilotTests(TestCase):
    def setUp(self):
        if connection.vendor != "postgresql":
            self.skipTest("Merchant TAX_RAG requires PostgreSQL pgvector")
        self.public = self._document("public", TEXT)
        self.release = build_index_release("builder", "bge-m3")
        activate_index_release("publisher", self.release.id, None)

    @staticmethod
    def _document(number, text, *, publish=True, merchant="", kind="LEGAL", start=None, end=None):
        rev = create_legal_document(
            "uploader", number, "LAW", "Quốc hội", number, f"https://vanban.example.test/{number}",
            text.encode(), "text/plain", "law.txt", start, end, knowledge_kind=kind, merchant_id=merchant,
        )
        if publish:
            review_legal_revision("reviewer", rev.document_id, rev.id, "APPROVE", "",
                                  expected_chunk_digest=revision_chunk_digest(rev))
        rev.chunks.update(dense_embedding=VECTOR, embedding_model="bge-m3")
        if publish:
            review_legal_revision("reviewer", rev.document_id, rev.id, "PUBLISH", "")
        return rev

    def test_exact_quote_offsets_and_release(self):
        def select(_base, _question, candidates):
            self.assertEqual(len(candidates), 1)
            self.assertIn(QUOTE, candidates[0]["text"])
            return QUOTE, candidates[0]
        with patch.object(tax_rag, "_embedding", return_value=VECTOR), patch.object(tax_rag, "_pick_evidence", side_effect=select):
            result = tax_rag.answer_tax_rag("Thuế giá trị gia tăng là gì?", "merchant-one", AS_OF)
        self.assertEqual(result["outcome"], "ANSWERED")
        self.assertEqual(result["answer"], QUOTE)
        self.assertEqual(result["indexReleaseId"], str(self.release.id))
        self.assertEqual(result["corpusHash"], self.release.corpus_hash)
        cite = result["citations"][0]
        self.assertEqual(cite["documentRevisionId"], str(self.public.id))
        self.assertEqual(cite["sourceUrl"], "https://vanban.example.test/public")
        self.assertEqual(cite["citationLabel"], "Điều 2")
        self.assertEqual(TEXT[cite["charStart"]:cite["charEnd"]], QUOTE)
        self.assertEqual(cite["excerpt"], result["answer"])

    def test_real_pgvector_scope_excludes_draft_private_nonlegal_expired_future(self):
        forbidden = [
            self._document("private", "Điều 3. PRIVATE OWN\n", merchant="merchant-one"),
            self._document("other", "Điều 3. PRIVATE OTHER\n", merchant="merchant-other"),
            self._document("nonlegal", "Điều 3. NON-LEGAL\n", kind="SYSTEM"),
            self._document("future", "Điều 3. FUTURE\n", start=date(2027, 1, 1)),
            self._document("expiry", "Điều 3. EXPIRED\n", end=AS_OF),
        ]
        draft = self._document("draft", "Điều 3. NEVER APPROVED\n", publish=False)
        after = build_index_release("builder", "bge-m3")
        self.assertTrue(all(rev.chunks.filter(index_memberships__release=after).exists() for rev in forbidden))
        after.chunk_memberships.create(chunk=draft.chunks.first())
        activate_index_release("publisher", after.id, self.release.id)
        with patch.object(tax_rag, "_embedding", return_value=VECTOR), patch.object(tax_rag, "_pick_evidence", return_value=None) as select:
            result = tax_rag.answer_tax_rag("Câu hỏi thử", "merchant-one", AS_OF)
        self.assertEqual(result["outcome"], "INSUFFICIENT_EVIDENCE")
        self.assertIsNone(result["answer"])
        self.assertEqual(result["citations"], [])
        self.assertEqual([entry["text"] for entry in select.call_args.args[2]], [TEXT])

    def test_rejects_fabricated_excerpt_and_never_falls_back_to_chat(self):
        with patch.object(tax_rag, "_embedding", return_value=VECTOR), patch.object(
                tax_rag, "_pick_evidence", return_value=("Không có trong bằng chứng", {"candidateIndex": 0})):
            result = tax_rag.answer_tax_rag("Câu hỏi thử", "merchant-one", AS_OF)
        self.assertEqual(result["outcome"], "INSUFFICIENT_EVIDENCE")
        self.assertEqual(result["citations"], [])

    def test_rechecks_retraction_after_inference(self):
        def retract(_base, _question, candidates):
            LegalDocumentRevision.objects.filter(id=self.public.id).update(review_status="RETRACTION_PENDING")
            return QUOTE, candidates[0]
        with patch.object(tax_rag, "_embedding", return_value=VECTOR), patch.object(tax_rag, "_pick_evidence", side_effect=retract):
            with self.assertRaises(MachineServiceError) as failure:
                tax_rag.answer_tax_rag("Câu hỏi thử", "merchant-one", AS_OF)
        self.assertEqual(failure.exception.code, "RAG_NOT_AVAILABLE")

    def test_unavailable_without_active_release_or_merchant_context(self):
        with self.assertRaises(MachineServiceError) as denied:
            tax_rag.answer_tax_rag("Câu hỏi thử", "", AS_OF)
        self.assertEqual(denied.exception.code, "FORBIDDEN")
        self.assertTrue(tax_rag.tax_rag_available())
        LegalIndexRelease.objects.filter(id=self.release.id).update(status="RETIRED")
        self.assertFalse(tax_rag.tax_rag_available())
        with patch.object(tax_rag, "_embedding") as embed, self.assertRaises(MachineServiceError):
            tax_rag.answer_tax_rag("Câu hỏi thử", "merchant-one", AS_OF)
        embed.assert_not_called()

    @override_settings(TAX_RAG_RUNTIME_ENABLED=False)
    def test_disabled_is_not_available_even_with_a_real_active_index(self):
        self.assertFalse(tax_rag.tax_rag_available())
