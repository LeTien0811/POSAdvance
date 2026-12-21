from datetime import date
from unittest.mock import patch

from django.test import TestCase
from django.urls import resolve
from rest_framework.test import APIRequestFactory, force_authenticate

from apps.common.authentication import KeycloakPrincipal
from apps.common.authorization import VerifiedContext
from apps.common.errors import MachineServiceError
from apps.conversation.models import Conversation, ConversationMessage
from apps.legal_knowledge.models import LegalChunk, LegalIndexRelease, LegalIndexReleaseChunk
from apps.legal_knowledge.services import create_legal_document
from .models import AiRequest


class MerchantTaxRagTests(TestCase):
    def setUp(self):
        self.actor = VerifiedContext(subject="owner", group_id="g", merchant_id="m1", store_id="s1")
        self.conv = Conversation.objects.create(owner_subject="owner", group_id="g", merchant_id="m1", store_id="s1",
                                                purpose=Conversation.Purpose.CHAT)
        self.release = LegalIndexRelease.objects.create(
            embedding_model="bge-m3", corpus_hash="a"*64, chunk_count=1, status="ACTIVE")
        revision = create_legal_document("legal-reviewer", "QA", "LAW", "", "QA1", "https://example.test/source",
                                         b"Article 1. A clear deadline applies here.", "text/plain", "qa.txt",
                                         date(2020,1,1), None)
        revision.review_status = "PUBLISHED"
        revision.save(update_fields=["review_status"])
        chunk = LegalChunk.objects.filter(revision=revision).first()
        LegalIndexReleaseChunk.objects.create(release=self.release, chunk=chunk)
        excerpt = chunk.verbatim_text[:25]
        self.answer = {"outcome":"ANSWERED", "answer":excerpt + " [1]", "indexReleaseId":str(self.release.pk),
                       "corpusHash":self.release.corpus_hash, "citations":[
                           {"index":1, "chunkId":str(chunk.pk), "documentRevisionId":str(revision.pk),
                            "sectionId":str(chunk.section_id), "sourceUrl":revision.source_url,
                            "excerpt":excerpt,"charStart":chunk.char_start,"charEnd":chunk.char_start+len(excerpt)}]}

    def call(self, path, method="get", data=None, actor=None, auth=None, available=True):
        actor = actor or self.actor
        request = getattr(APIRequestFactory(), method)(path, data=data, format="json", HTTP_IDEMPOTENCY_KEY="rag-key")
        force_authenticate(request, user=KeycloakPrincipal(subject=actor.subject, claims={}, bearer_token="qa-fixture"))
        match = resolve(path)
        patches = ("apps.ai_orchestration.views.require_permission",
                   "apps.conversation.views.require_permission",
                   "apps.ai_orchestration.capabilities.assistant_capabilities")
        with patch(patches[0], side_effect=auth or (lambda *a,**k:actor)), \
             patch(patches[1], return_value=actor), \
             patch(patches[2],return_value={"taxRag":available}):
            return match.func(request, **match.kwargs)

    def submit(self, **kwargs):
        return self.call("/api/v1/ai/requests","post",
                         {"requestType":"TAX_RAG","prompt":"When?","conversationId":str(self.conv.pk)},
                         **kwargs)

    def test_scoped_real_lifecycle_durable_idempotency_and_history(self):
        with patch("apps.legal_knowledge.tax_rag.answer_tax_rag",return_value=self.answer) as model:
            posted = self.submit()
            retry = self.submit(available=False)
        self.assertEqual(posted.status_code,202)
        self.assertEqual(posted.data["data"]["status"],"COMPLETED",posted.data)
        self.assertEqual(retry.data,posted.data)
        model.assert_called_once()
        pk=posted.data["data"]["requestId"]
        result=self.call(f"/api/v1/ai/requests/{pk}/result")
        self.assertEqual(result.data["data"]["responseKind"], "GROUNDED", result.data)
        other=VerifiedContext(subject="owner",group_id="g",merchant_id="m1",store_id="wrong")
        self.assertEqual(self.call(f"/api/v1/ai/requests/{pk}/result",actor=other).status_code,404)
        msgs=self.call(f"/api/v1/conversations/{self.conv.pk}/messages").data["data"]["items"]
        self.assertEqual(len(msgs),2)
        assistant=next(m for m in msgs if m["role"]=="ASSISTANT")
        self.assertEqual(assistant["requestId"],pk)
        self.assertEqual(assistant["indexReleaseId"],str(self.release.pk))
        self.assertEqual(assistant["responseKind"],"GROUNDED")
        self.assertEqual(ConversationMessage.objects.filter(conversation=self.conv).count(),2)

    def test_core_rechecks_after_runtime_and_discards_revoked_result(self):
        seen=[]
        def auth(request,permission,*args,**kwargs):
            seen.append(permission)
            if len(seen)>3:
                raise MachineServiceError("FORBIDDEN","revoked",http_status=403)
            return self.actor
        with patch("apps.legal_knowledge.tax_rag.answer_tax_rag",return_value=self.answer):
            response=self.submit(auth=auth)
        self.assertEqual(response.data["data"]["status"],"FAILED")
        self.assertEqual(response.data["data"]["errorCode"],"FORBIDDEN")
        self.assertFalse(AiRequest.objects.get().evidence_snapshots.exists())

    def test_missing_merchant_scope_and_inactive_index_do_not_enqueue(self):
        self.assertEqual(self.submit(actor=VerifiedContext(subject="m",group_id="g")).status_code,403)
        self.assertEqual(self.submit(available=False).status_code,503)
        self.assertFalse(AiRequest.objects.exists())

    def test_invalid_engine_excerpt_fails_without_message_evidence(self):
        self.answer["citations"][0]["excerpt"]="fabricated text"
        with patch("apps.legal_knowledge.tax_rag.answer_tax_rag",return_value=self.answer):
            response=self.submit()
        self.assertEqual(response.data["data"]["status"],"FAILED")
        self.assertEqual(response.data["data"]["errorCode"],"INVALID_CITATION")
        self.assertFalse(AiRequest.objects.get().evidence_snapshots.exists())


    def test_lost_http_client_expires_by_durable_poll_deadline(self):
        from django.utils import timezone
        from datetime import timedelta
        from .tax_rag import expire_tax_rag
        row = AiRequest.objects.create(owner_subject="owner", group_id="g", merchant_id="m1", store_id="s1",
            request_type="TAX_RAG", status="CPU_RUNNING", prompt="QA", deadline_at=timezone.now()-timedelta(seconds=1))
        self.assertEqual(expire_tax_rag(row.id).status, "TIMED_OUT")

    def test_index_rotation_between_generation_and_commit_never_releases_content(self):
        def rotate(*args):
            self.release.status = "RETIRED"
            self.release.save(update_fields=["status"])
            return self.answer
        with patch("apps.legal_knowledge.tax_rag.answer_tax_rag",side_effect=rotate):
            response=self.submit()
        self.assertEqual(response.data["data"]["status"],"FAILED")
        self.assertEqual(response.data["data"]["errorCode"],"RAG_NOT_AVAILABLE")
        self.assertFalse(AiRequest.objects.get().evidence_snapshots.exists())

    def test_empty_authoritative_evidence_completes_with_abstention(self):
        self.answer.update(outcome="INSUFFICIENT_EVIDENCE", answer=None, citations=[])
        with patch("apps.legal_knowledge.tax_rag.answer_tax_rag",return_value=self.answer):
            response=self.submit()
        self.assertEqual(response.data["data"]["status"],"COMPLETED")
        pk=response.data["data"]["requestId"]
        result=self.call(f"/api/v1/ai/requests/{pk}/result").data["data"]
        self.assertEqual(result["responseKind"],"INSUFFICIENT_EVIDENCE")
        self.assertEqual(result["citations"],[])
        self.assertEqual(result["answer"],"")

    def test_auto_and_explicit_chat_route_mixed_tax_to_rag_without_worker_fallback(self):
        for mode in ("AUTO", "CHAT"):
            with self.subTest(mode=mode), patch("apps.legal_knowledge.tax_rag.answer_tax_rag") as model:
                response=self.call("/api/v1/ai/requests","post",
                    {"requestType":mode,"prompt":"Xin chào, VAT được quy định thế nào?",
                     "conversationId":str(self.conv.pk)}, available=False)
                self.assertEqual(response.status_code,503)
                self.assertEqual(response.data["code"],"RAG_NOT_AVAILABLE")
                self.assertFalse(AiRequest.objects.exists())
                model.assert_not_called()

    def test_intro_is_named_system_greeting_and_survives_reload(self):
        with patch("apps.inference_runtime.services.current_availability", return_value={"status":"OFFLINE"}), \
             patch("apps.legal_knowledge.tax_rag.answer_tax_rag") as engine:
            response=self.call("/api/v1/ai/requests","post",
                {"requestType":"AUTO","prompt":"Bạn hỗ trợ được gì?",
                 "conversationId":str(self.conv.pk)})
        self.assertEqual(response.status_code,202)
        self.assertEqual(response.data["data"]["requestType"],"CHAT")
        self.assertEqual(response.data["data"]["status"],"COMPLETED")
        pk=response.data["data"]["requestId"]
        replay=self.call(f"/api/v1/ai/requests/{pk}/result").data["data"]
        self.assertEqual(replay["answerOrigin"],"SYSTEM_GREETING")
        self.assertIn("tự động",replay["answer"])
        msgs=self.call(f"/api/v1/conversations/{self.conv.pk}/messages").data["data"]["items"]
        self.assertEqual(next(m for m in msgs if m["role"]=="ASSISTANT")["answerOrigin"],"SYSTEM_GREETING")
        self.assertFalse(AiRequest.objects.get(pk=pk).chat_delegation)
        engine.assert_not_called()

    def test_general_auto_with_worker_uses_existing_chat_pipeline(self):
        actor=VerifiedContext(subject="owner", group_id="g", merchant_id="m1", store_id="s1", chat_delegation="fixture")
        with patch("apps.inference_runtime.services.current_availability", return_value={"status":"READY"}), \
             patch("apps.legal_knowledge.tax_rag.answer_tax_rag") as engine:
            response=self.call("/api/v1/ai/requests","post",
                {"requestType":"AUTO","prompt":"Viết lời mời khai trương ngắn.",
                 "conversationId":str(self.conv.pk)}, actor=actor)
        self.assertEqual(response.status_code,202)
        self.assertEqual(response.data["data"]["requestType"],"CHAT")
        self.assertEqual(response.data["data"]["status"],"GPU_READY")
        engine.assert_not_called()

    def _second_citation(self):
        first=self.answer["citations"][0]
        revision = create_legal_document("reviewer", "QA second", "LAW", "", "QA2",
                              "https://example.test/other",
                              b"Article 2. Another documented rule.", "text/plain", "qa.txt",
                              date(2020,1,1), None)
        revision.review_status="PUBLISHED"
        revision.save(update_fields=["review_status"])
        chunk=LegalChunk.objects.filter(revision=revision).first()
        LegalIndexReleaseChunk.objects.create(release=self.release, chunk=chunk)
        excerpt=chunk.verbatim_text[:25]
        second={"index":2,"chunkId":str(chunk.pk),"documentRevisionId":str(revision.pk),
             "sectionId":str(chunk.section_id),"sourceUrl":revision.source_url,"excerpt":excerpt,
             "charStart":chunk.char_start,"charEnd":chunk.char_start+len(excerpt)}
        self.answer.update(citations=[first,second],answer=f"{first['excerpt']} [1]\n{excerpt} [2]")

    def test_persists_and_reloads_two_independently_verbatim_references(self):
        self._second_citation()
        with patch("apps.legal_knowledge.tax_rag.answer_tax_rag",return_value=self.answer):
            response=self.submit()
        self.assertEqual(response.data["data"]["status"],"COMPLETED",response.data)
        pk=response.data["data"]["requestId"]
        result=self.call(f"/api/v1/ai/requests/{pk}/result").data["data"]
        self.assertEqual(result["answer"],self.answer["answer"])
        self.assertEqual([ref["index"] for ref in result["citations"]],[1,2])
        self.assertEqual(result["responseKind"],"GROUNDED")

    def test_one_bad_reference_rejects_entire_multi_reference_result(self):
        self._second_citation()
        self.answer["citations"][1]["charEnd"]-=1
        with patch("apps.legal_knowledge.tax_rag.answer_tax_rag",return_value=self.answer):
            response=self.submit()
        self.assertEqual(response.data["data"]["status"],"FAILED")
        self.assertEqual(response.data["data"]["errorCode"],"INVALID_CITATION")
        self.assertFalse(AiRequest.objects.get().evidence_snapshots.exists())


    def test_legacy_queued_tax_is_not_handed_to_the_general_worker(self):
        from .services import claim_ai_request
        row=AiRequest.objects.create(owner_subject="owner", group_id="g", merchant_id="m1", store_id="s1",
            request_type="CHAT", status="GPU_READY", prompt="Hướng dẫn kê khai VAT?")
        self.assertIsNone(claim_ai_request("worker",lambda req: None,request_types=["CHAT"]))
        row.refresh_from_db()
        self.assertEqual(row.error_code,"RAG_REQUIRES_RETRY")

    def test_general_worker_cannot_publish_tax_guidance_as_general(self):
        from .services import claim_ai_request, commit_ai_result
        actor=VerifiedContext(subject="owner",group_id="g",merchant_id="m1",store_id="s1",chat_delegation="fixture")
        response=self.call("/api/v1/ai/requests","post",
            {"requestType":"AUTO","prompt":"Viết lời mời khai trương ngắn.",
             "conversationId":str(self.conv.pk)}, actor=actor)
        row=claim_ai_request("worker",lambda req: None,request_types=["CHAT"])
        self.assertEqual(str(row.pk),response.data["data"]["requestId"])
        commit_ai_result(row.pk,"worker",row.fencing_token,
                         "Mức thuế VAT cho trường hợp này luôn là 5%.",revalidator=lambda req: None)
        result=self.call(f"/api/v1/ai/requests/{row.pk}/result").data["data"]
        self.assertNotIn("5%",result["answer"])
        self.assertEqual(result["responseKind"],"GENERAL")


    def test_pos_worker_preserves_operational_answer_that_mentions_printing_invoice(self):
        from .services import claim_ai_request, commit_ai_result
        actor=VerifiedContext(subject="owner",group_id="g",merchant_id="m1",store_id="s1",chat_delegation="fixture")
        response=self.call("/api/v1/ai/requests","post",
            {"requestType":"AUTO","prompt":"Tạo đơn hàng POS cần làm gì?",
             "conversationId":str(self.conv.pk)}, actor=actor)
        row=claim_ai_request("worker",lambda req: None,request_types=["CHAT"])
        self.assertEqual(str(row.pk),response.data["data"]["requestId"])
        answer="Mở POS, thêm sản phẩm, xác nhận thanh toán rồi in hóa đơn nếu cần."
        commit_ai_result(row.pk,"worker",row.fencing_token,answer,revalidator=lambda req: None)
        result=self.call(f"/api/v1/ai/requests/{row.pk}/result").data["data"]
        self.assertEqual(result["answer"],answer)
        self.assertEqual(result["responseKind"],"GENERAL")
