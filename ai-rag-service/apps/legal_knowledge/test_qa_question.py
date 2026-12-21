from contextlib import ExitStack
from types import SimpleNamespace
from unittest.mock import MagicMock, patch
from uuid import uuid4

from django.test import SimpleTestCase, override_settings
from django.urls import resolve
from rest_framework.test import APIRequestFactory, force_authenticate

from apps.common.authorization import VerifiedContext
from apps.common.errors import MachineServiceError

from . import qa_question as qa, views

DIGEST = "a" * 64
QUOTE = "Đăng ký trước ngày 30 tháng 6."
EVIDENCE = {"chunkId": "ch-a", "ordinal": 3, "text": f"Lịch tiếp nhận. {QUOTE}",
            "citationLabel": "Điều 1", "pageNumber": 2}


@override_settings(LEGAL_QA_QUESTION_ENABLED=True)
class QuestionServiceTests(SimpleTestCase):
    def setUp(self):
        self.revision = SimpleNamespace(id=uuid4(), document_id=uuid4(), review_status="APPROVED",
                                        source_url="https://example.invalid/law")

    def call(self, **kwargs):
        with ExitStack() as stack:
            self.digest = stack.enter_context(patch.object(qa, "revision_chunk_digest",
                                                           return_value=kwargs.get("digest", DIGEST)))
            self.status = stack.enter_context(patch.object(qa, "review_embedding_status",
                                                           return_value=kwargs.get("status", "READY")))
            self.base = stack.enter_context(patch.object(qa, "_ollama_base", return_value="http://127.0.0.1:11434"))
            self.embed = stack.enter_context(patch.object(qa, "_embedding", return_value=[1.0]))
            self.retrieve = stack.enter_context(patch.object(qa, "_citations",
                                                             return_value=kwargs.get("candidates", [EVIDENCE])))
            self.pick = stack.enter_context(patch.object(qa, "_pick_evidence", return_value=(QUOTE, EVIDENCE)))
            self.reload = stack.enter_context(patch.object(qa.LegalDocumentRevision.objects, "filter"))
            self.reload.return_value.first.return_value = kwargs.get("current", self.revision)
            return qa.test_revision_question(self.revision, DIGEST, "Hạn đăng ký?")

    def test_exact_revision_and_cited_answer(self):
        data = self.call()
        self.retrieve.assert_called_once_with(self.revision, [1.0])
        self.reload.assert_called_once_with(id=self.revision.id, document_id=self.revision.document_id)
        self.assertEqual(data, {"outcome": "ANSWERED", "answer": QUOTE, "citations": [EVIDENCE],
                                "sourceUrl": self.revision.source_url, "chunkDigest": DIGEST})

    def test_no_evidence_does_not_call_generator(self):
        data = self.call(candidates=[])
        self.pick.assert_not_called()
        self.assertEqual(data["outcome"], "INSUFFICIENT_EVIDENCE")
        self.assertEqual(data["citations"], [])
        self.assertIsNone(data["answer"])

    def test_disabled_pending_stale_and_published_are_rejected(self):
        for flags, code in [
            ({"status": "PENDING"}, "LEGAL_QA_NOT_READY"),
            ({"digest": "b" * 64}, "CHUNK_REVIEW_CHANGED"),
        ]:
            with self.subTest(flags=flags), self.assertRaises(MachineServiceError) as err:
                self.call(**flags)
            self.assertEqual(err.exception.code, code)
            self.base.assert_not_called()
        self.revision.review_status = "PUBLISHED"
        with self.assertRaisesRegex(MachineServiceError, "chưa công bố"):
            self.call()
        self.base.assert_not_called()
        with override_settings(LEGAL_QA_QUESTION_ENABLED=False), self.assertRaises(MachineServiceError) as err:
            self.call()
        self.assertEqual(err.exception.code, "LEGAL_QA_DISABLED")
        self.base.assert_not_called()

    def test_racing_publication_never_returns_quote(self):
        newer = SimpleNamespace(**{**vars(self.revision), "review_status": "PUBLISHED"})
        with self.assertRaises(MachineServiceError) as err:
            self.call(current=newer)
        self.assertEqual(err.exception.code, "LEGAL_QA_NOT_READY")
        self.pick.assert_called_once()

    def test_database_query_uses_only_selected_revision_model_and_bounded_distance(self):
        chunk = SimpleNamespace(id="ch-a", ordinal=3, verbatim_text=EVIDENCE["text"], section_id=uuid4(),
                                section=SimpleNamespace(citation_label="Điều 1", page_number=2))
        with patch.object(qa, "CosineDistance", return_value="distance") as distance:
            self.revision.chunks = MagicMock()
            first = self.revision.chunks.filter
            scoped = first.return_value.select_related.return_value.annotate.return_value.filter
            order = scoped.return_value.order_by
            order.return_value.__getitem__.return_value = [chunk]
            data = qa._citations(self.revision, [1.0])
        first.assert_called_once_with(embedding_model=qa.settings.EMBEDDING_MODEL.strip(),
                                      dense_embedding__isnull=False)
        distance.assert_called_once_with("dense_embedding", [1.0])
        scoped.assert_called_once_with(qa_distance__lte=qa.MAX_COSINE_DISTANCE)
        order.return_value.__getitem__.assert_called_once_with(slice(None, qa.MAX_CANDIDATES, None))
        self.assertEqual(data, [EVIDENCE])

    def test_model_quote_matches_pdf_wrapping_but_returns_verbatim_slice(self):
        verbatim = "Đăng ký trước ngày 30 \n tháng 6."
        source = dict(EVIDENCE, text="Điều 2.\n" + verbatim)
        choices = (
            ('{"candidate":1,"quote":"Đăng ký trước ngày 30 tháng 6."}', (verbatim, source)),
            ('{"candidate":1,"quote":"Đăng ký trước ngày 29 tháng 6."}', None),
            ('{"candidate":null,"quote":""}', None),
        )
        for content, expected in choices:
            with self.subTest(content=content), patch.object(
                qa, "_post", return_value={"message": {"content": content}},
            ):
                self.assertEqual(qa._pick_evidence("http://127.0.0.1:11434", "?", [source]), expected)

    def test_model_can_only_return_exact_quote_in_known_candidate(self):
        for content, expected in [
            ('{"candidate":1,"quote":"Đăng ký trước ngày 30 tháng 6."}', (QUOTE, EVIDENCE)),
            ('{"candidate":2,"quote":"Đăng ký trước ngày 30 tháng 6."}', None),
            ('{"candidate":true,"quote":"Đăng ký trước ngày 30 tháng 6."}', None),
            ('{"candidate":1,"quote":"Đăng ký trước ngày 29 tháng 6."}', None),
            ('{"candidate":null,"quote":""}', None),
            ('Trả lời từ trí nhớ', None),
        ]:
            with self.subTest(content=content), patch.object(qa, "_post",
                                                              return_value={"message": {"content": content}}) as post:
                self.assertEqual(qa._pick_evidence("http://127.0.0.1:11434", "?", [EVIDENCE]), expected)
                self.assertNotIn("think", post.call_args.args[2])

    def test_invalid_vector_never_reaches_retrieval(self):
        with override_settings(EMBEDDING_DIMENSIONS=2):
            for vector in [[1], [0, 0], [True, 1], [1, float("nan")], "1,2"]:
                with self.subTest(vector=vector), patch.object(qa, "_post", return_value={"embedding": vector}):
                    with self.assertRaises(MachineServiceError) as err:
                        qa._embedding("http://127.0.0.1:11434", "Câu hỏi?")
                    self.assertEqual(err.exception.code, "LEGAL_QA_RUNTIME_UNAVAILABLE")

    def test_runtime_host_must_remain_loopback(self):
        with patch.object(qa, "connection", SimpleNamespace(vendor="postgresql")):
            with override_settings(OLLAMA_BASE_URL="http://127.0.0.1:11434/"):
                self.assertEqual(qa._ollama_base(), "http://127.0.0.1:11434")
            for url in ("https://example.invalid", "http://127.0.0.1:11434/api/other",
                        "http://me@localhost:11434", "http://localhost:demo"):
                with self.subTest(url=url), override_settings(OLLAMA_BASE_URL=url):
                    with self.assertRaises(MachineServiceError) as err:
                        qa._ollama_base()
                    self.assertEqual(err.exception.http_status, 503)


class QuestionApiTests(SimpleTestCase):
    def setUp(self):
        self.document = uuid4()
        self.revision = SimpleNamespace(id=uuid4(), created_by_subject="maker")
        self.path = f"/api/v1/legal-documents/{self.document}/revisions/{self.revision.id}/test-question"

    def call(self, actor, question=" Hạn đăng ký? ", reviewer=None, allowed=True):
        request = APIRequestFactory().post(self.path, {
            "expectedChunkDigest": DIGEST, "question": question
        }, format="json")
        match = resolve(self.path)
        force_authenticate(request, user=SimpleNamespace(is_authenticated=True))
        with (patch.object(views, "require_permission", side_effect=[actor, reviewer]) as permissions,
              patch.object(views, "_get_visible_document") as visible,
              patch.object(views.LegalDocumentRevision.objects, "filter") as records,
              patch.object(views._RevisionQuestionThrottle, "allow_request", return_value=allowed),
              patch.object(views._RevisionQuestionThrottle, "wait", return_value=1),
              patch.object(views, "test_revision_question",
                           return_value={"outcome": "INSUFFICIENT_EVIDENCE"}) as service):
            records.return_value.first.return_value = self.revision
            response = match.func(request, **match.kwargs)
        return response, service, permissions, visible, records

    def test_guest_is_rejected_before_document_resolution(self):
        request = APIRequestFactory().post(self.path, {"question": "?"}, format="json")
        match = resolve(self.path)
        with patch.object(views, "_system_review_revision") as lookup:
            response = match.func(request, **match.kwargs)
        self.assertEqual(response.status_code, 401)
        lookup.assert_not_called()

    def test_system_maker_can_test_own_revision(self):
        response, service, permissions, _, records = self.call(VerifiedContext(subject="maker", is_system_actor=True))
        self.assertEqual(response.status_code, 200)
        self.assertIn("traceId", response.data["meta"])
        self.assertEqual(response["Cache-Control"], "no-store")
        service.assert_called_once_with(self.revision, DIGEST, "Hạn đăng ký?")
        records.assert_called_once_with(id=self.revision.id, document_id=self.document)
        self.assertEqual([call.args[1] for call in permissions.call_args_list], ["machine.legal.search"])

    def test_merchant_cannot_load_revision_or_call_model(self):
        response, service, _, visible, records = self.call(VerifiedContext(subject="maker", is_system_actor=False))
        self.assertEqual(response.status_code, 404)
        service.assert_not_called()
        visible.assert_not_called()
        records.assert_not_called()

    def test_non_maker_requires_verified_same_system_approver(self):
        actor = VerifiedContext(subject="reviewer", is_system_actor=True)
        response, service, permissions, _, _ = self.call(actor, reviewer=actor)
        self.assertEqual(response.status_code, 200)
        self.assertEqual([call.args[1] for call in permissions.call_args_list],
                         ["machine.legal.search", "machine.legal.approve"])
        service.assert_called_once()
        response, service, *_ = self.call(actor, reviewer=VerifiedContext(subject="other", is_system_actor=True))
        self.assertEqual(response.status_code, 403)
        service.assert_not_called()

    def test_blank_oversized_and_rate_limited_questions_never_infer(self):
        actor = VerifiedContext(subject="maker", is_system_actor=True)
        for question, allowed, status in [("   ", True, 400), ("x" * 1001, True, 400), ("?", False, 429)]:
            with self.subTest(status=status):
                response, service, *_ = self.call(actor, question, allowed=allowed)
                self.assertEqual(response.status_code, status)
                service.assert_not_called()
