from types import SimpleNamespace
from unittest.mock import patch
from uuid import uuid4

from django.test import SimpleTestCase
from rest_framework.test import APIRequestFactory, force_authenticate

from apps.common.authentication import KeycloakPrincipal
from apps.common.authorization import VerifiedContext
from . import views
from .answer_contract import answer_contract


class AiAnswerContractTests(SimpleTestCase):
    def test_chat_never_recategorizes_itself_as_grounded(self):
        result = answer_contract(SimpleNamespace(request_type="CHAT"), "Chào!", [{"index": 1}])
        self.assertEqual(result["responseKind"], "GENERAL")
        self.assertEqual(result["answer"], "Chào!")
        self.assertEqual(result["citations"], [])

    def test_rag_only_returns_content_for_pinned_and_verified_citation(self):
        release = uuid4()
        citation = {
            "index": 1, "legalRevisionId": str(uuid4()), "legalSectionId": str(uuid4()),
            "sourceUrl": "https://example.invalid/source",
        }
        request = SimpleNamespace(request_type="TAX_RAG", index_release_id=release)
        validation = SimpleNamespace(validation_status="PASS", evidence_snapshot=SimpleNamespace(
            index_release_id=release, items=[citation]))
        self.assertEqual(answer_contract(request, "Kết quả [1].", [citation], validation)["responseKind"],
                         "GROUNDED")
        wrongly_linked = {**citation, "sourceUrl": "https://example.invalid/other"}
        for answer in (
            answer_contract(request, "Không được hiện.", [wrongly_linked], validation),
            answer_contract(request, "Không được hiện.", [citation], None),
            answer_contract(request, "Không được hiện.", [], validation),
        ):
            self.assertEqual(answer["responseKind"], "INSUFFICIENT_EVIDENCE")
            self.assertEqual(answer["answer"], "")
            self.assertEqual(answer["citations"], [])

    def test_rag_before_readiness_is_rejected_without_enqueuing(self):
        request = APIRequestFactory().post("/api/v1/ai/requests",
                                          {"requestType": "TAX_RAG", "prompt": "Câu hỏi QA", "conversationId": str(uuid4())},
                                          format="json", HTTP_IDEMPOTENCY_KEY="qa-rag")
        force_authenticate(request, user=KeycloakPrincipal(
            subject="qa", claims={}, bearer_token="fixture"))
        with patch.object(views, "require_permission", return_value=VerifiedContext(
                subject="qa", merchant_id="qa-merchant")) as permission, \
             patch.object(views.AiRequest.objects, "filter") as requests, \
             patch("apps.ai_orchestration.capabilities.assistant_capabilities", return_value={"taxRag": False}), \
             patch.object(views, "accept_ai_request") as accept:
            requests.return_value.exists.return_value = False
            response = views.AiRequestListView.as_view()(request)
        self.assertEqual(response.status_code, 503)
        self.assertEqual(response.data["code"], "RAG_NOT_AVAILABLE")
        permission.assert_called_once()
        accept.assert_not_called()
