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
        def select(_base, _question, _parts, candidates):
            self.assertEqual(len(candidates), 1)
            self.assertIn(QUOTE, candidates[0].text)
            return [{"part": 1, "candidate": 1, "quote": QUOTE}]
        with patch.object(tax_rag, "_embedding", return_value=VECTOR), patch.object(tax_rag, "_pick_evidence", side_effect=select):
            result = tax_rag.answer_tax_rag("Thuế giá trị gia tăng là gì?", "merchant-one", AS_OF)
        self.assertEqual(result["outcome"], "ANSWERED")
        self.assertEqual(result["answer"], QUOTE + " [1]")
        self.assertEqual(result["indexReleaseId"], str(self.release.id))
        self.assertEqual(result["corpusHash"], self.release.corpus_hash)
        cite = result["citations"][0]
        self.assertEqual(cite["documentRevisionId"], str(self.public.id))
        self.assertEqual(cite["sourceUrl"], "https://vanban.example.test/public")
        self.assertEqual(cite["citationLabel"], "Điều 2")
        self.assertEqual(TEXT[cite["charStart"]:cite["charEnd"]], QUOTE)
        self.assertEqual(cite["excerpt"], QUOTE)
        self.assertEqual(cite["index"], 1)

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
        self.assertEqual([entry.text for entry in select.call_args.args[3]], [TEXT])

    def test_rejects_fabricated_excerpt_and_never_falls_back_to_chat(self):
        with patch.object(tax_rag, "_embedding", return_value=VECTOR), patch.object(
                tax_rag, "_pick_evidence", return_value=[{"part": 1, "candidate": 1, "quote": "Không có trong bằng chứng"}]):
            result = tax_rag.answer_tax_rag("Câu hỏi thử", "merchant-one", AS_OF)
        self.assertEqual(result["outcome"], "INSUFFICIENT_EVIDENCE")
        self.assertEqual(result["citations"], [])

    def test_rechecks_retraction_after_inference(self):
        def retract(_base, _question, _parts, candidates):
            LegalDocumentRevision.objects.filter(id=self.public.id).update(review_status="RETRACTION_PENDING")
            return [{"part": 1, "candidate": 1, "quote": QUOTE}]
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

    def test_hybrid_ranking_recovers_exact_vietnamese_keyword_from_outside_vector_cutoff(self):
        phrase = "Giá tính thuế của hàng hóa khuyến mại theo đúng quy định bằng không."
        targeted = self._document("khuyen-mai", "Điều 7. Khuyến mại\n" + phrase + "\n")
        # Deliberately orthogonal to the query vector: this specific result must come from BM25.
        targeted.chunks.update(dense_embedding=[0.0, 1.0] + [0.0] * 1022)
        release = build_index_release("builder", "bge-m3")
        activate_index_release("publisher", release.id, self.release.id)

        def select(_base, _question, _parts, candidates):
            self.assertLessEqual(len(candidates), 5)
            index = next(i for i, c in enumerate(candidates, 1) if phrase in c.text)
            return [{"part": 1, "candidate": index, "quote": phrase}]
        with patch.object(tax_rag, "_embedding", return_value=VECTOR), patch.object(tax_rag, "_pick_evidence", side_effect=select):
            result = tax_rag.answer_tax_rag("Giá tính thuế hàng hóa khuyến mại thế nào?", "merchant-one", AS_OF)
        self.assertEqual(result["answer"], phrase + " [1]")
        self.assertEqual(result["citations"][0]["citationLabel"], "Điều 7")

    def test_combines_two_hcm_legal_parts_and_refuses_missing_part(self):
        timing = "Thời điểm chuyển giao không phân biệt đã thu được tiền hay chưa thu được tiền."
        self._document("thoi-diem", "Điều 8. Thời điểm thuế\n" + timing + "\n")
        release = build_index_release("builder", "bge-m3")
        activate_index_release("publisher", release.id, self.release.id)
        question = "Điều 2 định nghĩa thuế thế nào?; Điều 8 phân biệt đã thu tiền không?"
        def select(_base, _question, parts, candidates):
            self.assertEqual(len(parts), 2)
            return [{"part": part, "candidate": next(i for i, c in enumerate(candidates, 1) if quote in c.text),
                     "quote": quote} for part, quote in [(1, QUOTE), (2, timing)]]
        with patch.object(tax_rag, "_embedding", return_value=VECTOR), patch.object(tax_rag, "_pick_evidence", side_effect=select):
            result = tax_rag.answer_tax_rag(question, "merchant-one", AS_OF)
        self.assertEqual(result["answer"], f"{QUOTE} [1]\n{timing} [2]")
        self.assertEqual([c["index"] for c in result["citations"]], [1, 2])
        self.assertEqual([c["citationLabel"] for c in result["citations"]], ["Điều 2", "Điều 8"])

        with patch.object(tax_rag, "_embedding", return_value=VECTOR), patch.object(
                tax_rag, "_pick_evidence", side_effect=lambda *args: select(*args)[:1]):
            result = tax_rag.answer_tax_rag(question, "merchant-one", AS_OF)
        self.assertEqual(result["outcome"], "INSUFFICIENT_EVIDENCE")
        self.assertEqual(result["citations"], [])

    def test_bounded_cross_reference_from_same_revision_and_no_flattened_pdf_formula(self):
        formula = "Giá chưa có thuế giá trị gia tăng = Giá thanh toán 1 + thuế suất."
        linked_rule = "Nếu giá đã có thuế, căn cứ công thức theo quy định tại Điều 7 của Luật này."
        self._document("lien-quan", f"Điều 7. Công thức\n{formula}\nĐiều 11. Giá đã có thuế\n{linked_rule}\n")
        release = build_index_release("builder", "bge-m3")
        activate_index_release("publisher", release.id, self.release.id)
        def select(_base, _question, _parts, candidates):
            self.assertIn("Điều 11", [c.label for c in candidates])
            index = next(i for i, c in enumerate(candidates, 1) if c.label == "Điều 7")
            return [{"part": 1, "candidate": index, "quote": formula}]
        with patch.object(tax_rag, "_embedding", return_value=VECTOR), patch.object(tax_rag, "_pick_evidence", side_effect=select):
            result = tax_rag.answer_tax_rag("Điều 11 dẫn tới công thức giá đã có thuế nào?", "merchant-one", AS_OF)
        self.assertEqual(result["outcome"], "INSUFFICIENT_EVIDENCE")

    def test_exact_pdf_line_wrap_and_numeric_boundaries(self):
        self.assertEqual(tax_rag._exact_excerpt("1. Không phân biệt đã thu được tiền.", "1. Không phân biệt đã thu\nđược tiền."),
                         "1. Không phân biệt đã thu\nđược tiền.")
        self.assertIsNone(tax_rag._exact_excerpt("1% cho hoạt động kinh doanh", "11% cho hoạt động kinh doanh"))

    def test_anchor_preserves_exact_qualifier_and_rejects_generic_related_tax(self):
        before = "Đối với hàng hóa là thời điểm chuyển giao."
        full = "Đối với hàng hóa là thời điểm chuyển giao, không phân biệt đã thu được tiền hay chưa thu được tiền;"
        part = "Thời điểm xác định thuế đối với bán hàng có phân biệt đã thu được tiền hay chưa?"
        excerpt = "Đối với hàng hóa là thời điểm chuyển giao"
        self.assertEqual(tax_rag._retain_qualifiers(excerpt, full, part), full)
        self.assertIsNone(tax_rag._retain_qualifiers(excerpt, before, part))

    def test_introductory_formula_stub_cannot_satisfy_formula_question(self):
        stub = "Giá tính thuế được xác định theo công thức sau:"
        s = tax_rag._Source("ch", "rev", "sec", "Văn bản", "Điều 7 điểm k", "https://example.test",
                            "a" * 64, stub, 0)
        self.assertEqual(tax_rag._validated_excerpts([{"part": 1, "candidate": 1, "quote": stub}],
                                                    ["Công thức tại Điều 7 là gì?"], [s]), [])

    def test_general_payment_rejects_export_and_negative_expense_clause(self):
        q = "Điều kiện về chứng từ thanh toán để được khấu trừ thuế GTGT đầu vào theo Luật này là gì?"
        general = ("b) Có chứng từ thanh toán không dùng tiền mặt đối với hàng hóa, dịch vụ mua vào, "
                   "trừ một số trường hợp đặc thù theo quy định của Chính phủ;")
        export = "c) Đối với hàng hóa xuất khẩu, phải có chứng từ thanh toán không dùng tiền mặt và tờ khai."
        expense = ("e) Trừ số thuế của hàng hóa mua vào không có chứng từ thanh toán không dùng tiền mặt "
                   "theo quy định của Chính phủ;")
        self.assertTrue(tax_rag.has_anchors(general, q))
        self.assertFalse(tax_rag.has_anchors(export, q))
        self.assertFalse(tax_rag.has_anchors(expense, q))

    def test_goods_timing_single_exact_clause_covers_both_questions(self):
        q = ("Bán hàng ghi nợ chưa thu tiền có phải tính thuế GTGT không? "
             "Thời điểm xác định thuế GTGT đối với hàng hóa là khi nào?")
        quote = ("a) Đối với hàng hóa là thời điểm chuyển giao, "
                 "không phân biệt đã thu được tiền hay chưa thu được tiền;")
        src = tax_rag._Source("ch", "rev", "sec", "Văn bản", "Điều 8 điểm a", "https://example.test",
                              "a" * 64, quote + "\n\nFooter", 30)
        parts = tax_rag.question_parts(q)
        with patch.object(tax_rag, "_post") as post:
            selected = tax_rag._pick_evidence("unused", q, parts, [src])
        post.assert_not_called()
        self.assertEqual(tax_rag._validated_excerpts(selected, parts, [src]), [(src, quote)])

    def test_exact_out_of_corpus_amount_rejects_delegation_and_unrelated_amount(self):
        q = ("Trong Luật Thuế GTGT này, mức doanh thu năm cụ thể bằng bao nhiêu tiền thì hộ, "
             "cá nhân kinh doanh thuộc đối tượng không chịu thuế GTGT?")
        self.assertFalse(tax_rag.has_anchors(
            "Chính phủ quy định doanh thu năm của hộ, cá nhân thuộc đối tượng không chịu thuế.", q))
        self.assertFalse(tax_rag.has_anchors(
            "Cơ sở kinh doanh có doanh thu hằng năm 01 tỷ đồng trở lên, trừ hộ, cá nhân kinh doanh.", q))
        self.assertFalse(tax_rag.has_anchors("Sản phẩm phần mềm.", "Phần mềm có chịu thuế GTGT không?"))

    def test_deduction_eligibility_requires_positive_amount_and_verified_scope(self):
        from dataclasses import replace
        q = ("Doanh nghiệp có doanh thu hằng năm bao nhiêu thì áp dụng phương pháp khấu trừ thuế? "
             "Hộ kinh doanh có được tự nguyện đăng ký phương pháp khấu trừ không?")
        parts = tax_rag.question_parts(q)
        amount = ("a) Cơ sở kinh doanh có doanh thu hằng năm từ bán hàng hóa từ 17 triệu đồng trở lên, "
                  "trừ hộ, cá nhân kinh doanh;")
        below = amount.replace("từ 17 triệu đồng trở lên", "dưới 17 triệu đồng")
        voluntary = "b) Cơ sở kinh doanh tự nguyện áp dụng phương pháp khấu trừ thuế, trừ hộ, cá nhân kinh doanh;"
        src = tax_rag._Source("ch", "rev", "sec", "Văn bản", "Điều 11 điểm a", "https://example.test",
                              "a" * 64, amount, 30, True)
        wrong = replace(src, chunk_id="wrong", label="Điều 12 điểm a", deduction_scope=False, text=below)
        option = replace(src, chunk_id="option", label="Điều 11 điểm b", text=voluntary)
        with patch.object(tax_rag, "_post") as post:
            selected = tax_rag._pick_evidence("unused", q, parts, [wrong, src, option])
        post.assert_not_called()
        self.assertEqual(tax_rag._validated_excerpts(selected, parts, [wrong, src, option]),
                         [(src, amount), (option, voluntary)])
        self.assertEqual(tax_rag._validated_excerpts([
            {"part": 1, "candidate": 1, "quote": below},
            {"part": 2, "candidate": 3, "quote": voluntary},
        ], parts, [wrong, src, option]), [])
        self.assertEqual(tax_rag._pick_evidence("unused", q, parts, [src, replace(src, chunk_id="dup"), option]), [])
