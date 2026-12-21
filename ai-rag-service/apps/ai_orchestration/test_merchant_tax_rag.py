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
        self.answer = {"outcome":"ANSWERED", "answer":excerpt, "indexReleaseId":str(self.release.pk),
                       "corpusHash":self.release.corpus_hash, "citations":[
                           {"chunkId":str(chunk.pk), "documentRevisionId":str(revision.pk),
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
