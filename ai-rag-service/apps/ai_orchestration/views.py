"""API ai_orchestration: nhận request, trạng thái, kết quả, hủy, verification,
ops outbox/route/stages (MCS-24, 33, 38, 39, 40, 41, 43, 44, 46).

Mọi lần đọc kết quả đều kiểm quyền lại tại thời điểm thao tác, kể cả sau
reconnect hoặc khi request đã chờ GPU lâu (MCS-44/46).
"""
from uuid import uuid4

from django.conf import settings
from rest_framework import serializers, status
from rest_framework.views import APIView

from apps.common.authorization import owned_scope_filters, require_permission
from apps.common.errors import MachineServiceError
from apps.common.responses import (data_response, list_response,
                                   parse_limit)

from .models import AiRequest, EventOutbox
from .services import accept_ai_request, cancel_request, owned_request


class CreateAiRequestDTO(serializers.Serializer):
    conversationId = serializers.UUIDField(required=False, allow_null=True, default=None)
    requestType = serializers.CharField(max_length=16)
    prompt = serializers.CharField()
    effectiveAt = serializers.DateField(required=False, allow_null=True, default=None)
    context = serializers.DictField(required=False, default=dict)


class CancelAiRequestDTO(serializers.Serializer):
    reason = serializers.CharField(required=False, allow_blank=True, default="")
    expectedVersion = serializers.IntegerField()


def _request_payload(request: AiRequest) -> dict:
    return {"requestId": str(request.id), "status": request.status,
            "requestType": request.request_type, "version": request.version,
            "conversationId": str(request.conversation_id) if request.conversation_id else None,
            "statusUrl": f"/api/v1/ai/requests/{request.id}",
            "errorCode": request.error_code or None,
            "createdAt": request.created_at.isoformat()}


class AiRequestListView(APIView):
    """GET/POST /api/v1/ai/requests (MCS-38/44, BUG-007).

    GET chỉ liệt kê request của chính actor trong phạm vi merchant đã xác
    minh, lọc theo status canonical; đọc danh sách/lịch sử không phụ thuộc
    availability của worker (offline vẫn đọc được, DEC-16.1).
    """

    def get(self, request):
        context = require_permission(request, "machine.ai.request.read")
        from django.db.models import Q
        from apps.common.idempotency import actor_scope
        requests = AiRequest.objects.filter(**owned_scope_filters(context)).filter(
            ~Q(request_type__in=[AiRequest.RequestType.CHAT, AiRequest.RequestType.TAX_RAG]) | Q(**actor_scope(context))
        ).order_by("-created_at")
        status_filter = request.query_params.get("status", "")
        if status_filter:
            if status_filter not in AiRequest.Status.values:
                raise MachineServiceError(
                    "VALIDATION_ERROR", "status không thuộc enum canonical.",
                    http_status=400)
            requests = requests.filter(status=status_filter)
        return list_response([_request_payload(item)
                              for item in requests[:parse_limit(request)]],
                             request, total=requests.count())

    def post(self, request):
        serializer = CreateAiRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        if len(data["prompt"]) > settings.AI_MAX_PROMPT_CHARS:
            raise MachineServiceError("PAYLOAD_TOO_LARGE", "prompt vượt giới hạn.", http_status=413)
        from .intent import is_social_greeting, resolve_request_type
        data["requestType"] = resolve_request_type(data["requestType"], data["prompt"])
        # A bounded exact social alias is a transparent, deterministic intro, not a model output.
        system_greeting = (data["requestType"] == AiRequest.RequestType.CHAT
                           and is_social_greeting(data["prompt"]))
        # merchantId trong context chỉ là yêu cầu chọn phạm vi để Authorization
        # xác minh; không bao giờ dùng làm phạm vi đã cấp.
        requested_merchant = (data["context"] or {}).get("merchantId")
        chat_mode = data["requestType"] == AiRequest.RequestType.CHAT
        request_id = uuid4() if chat_mode and not system_greeting else None
        context = require_permission(
            request, "machine.ai.request.create",
            "ai_request" if request_id else "", str(request_id) if request_id else "",
            requested_merchant_id=requested_merchant)
        rag_mode = data["requestType"] == AiRequest.RequestType.TAX_RAG
        if rag_mode:
            from .tax_rag import validate_tax_scope
            from .capabilities import assistant_capabilities
            validate_tax_scope(context)
            if len(data["prompt"]) > 1000:
                raise MachineServiceError("INVALID_REQUEST", "Câu hỏi tra cứu tối đa 1.000 ký tự.", http_status=400)
            if not data["conversationId"] or not request.headers.get("Idempotency-Key", "").strip():
                raise MachineServiceError("INVALID_REQUEST",
                    "Tra cứu có nguồn cần hội thoại và khóa yêu cầu.", http_status=400)
            from apps.common.idempotency import actor_scope
            same_key = AiRequest.objects.filter(**actor_scope(context),
                idempotency_key=request.headers["Idempotency-Key"]).exists()
            if not same_key and not assistant_capabilities(context)["taxRag"]:
                raise MachineServiceError(
                    "RAG_NOT_AVAILABLE", "Tra cứu có nguồn chưa sẵn sàng.", http_status=503)
        if chat_mode and (context.is_system_actor or not (context.group_id or context.merchant_id)):
            raise MachineServiceError("FORBIDDEN", "CHAT chỉ hỗ trợ business WorkingContext.", http_status=403)
        if request_id and not context.chat_delegation:
            raise MachineServiceError("CHAT_DELEGATION_UNAVAILABLE",
                "Core chưa cấp bằng chứng ủy quyền CHAT.", http_status=503)
        if data["conversationId"]:
            conversation_context = require_permission(request, "machine.conversation.use",
                "conversation", str(data["conversationId"]), requested_merchant_id=requested_merchant)
            from apps.common.idempotency import actor_scope
            if actor_scope(conversation_context) != actor_scope(context):
                raise MachineServiceError("FORBIDDEN", "Ngữ cảnh hội thoại không khớp.", http_status=403)
            if chat_mode or rag_mode:
                message_context = require_permission(request, "machine.conversation.message.create",
                    "conversation", str(data["conversationId"]), requested_merchant_id=requested_merchant)
                if actor_scope(message_context) != actor_scope(context):
                    raise MachineServiceError("FORBIDDEN", "Ngữ cảnh message không khớp.", http_status=403)
        ai_request = accept_ai_request(
            context, data["conversationId"], data["requestType"], data["prompt"],
            data["effectiveAt"], data["context"],
            request.headers.get("Idempotency-Key", ""), request_id=request_id,
            system_greeting=system_greeting)
        if rag_mode:
            from .tax_rag import run_tax_rag
            def reauthorize():
                fresh = require_permission(request, "machine.ai.request.create",
                                           requested_merchant_id=requested_merchant)
                validate_tax_scope(fresh)
                for permission in ("machine.conversation.use", "machine.conversation.message.create"):
                    scoped = require_permission(request, permission, "conversation",
                        str(data["conversationId"]), requested_merchant_id=requested_merchant)
                    if actor_scope(scoped) != actor_scope(fresh):
                        raise MachineServiceError("FORBIDDEN", "Ngữ cảnh hội thoại không khớp.", http_status=403)
                return fresh
            ai_request = run_tax_rag(ai_request.id, reauthorize)
        return data_response(_request_payload(ai_request),
                             status.HTTP_202_ACCEPTED)


class AiRequestDetailView(APIView):
    """GET /api/v1/ai/requests/{id}: trạng thái cho polling/reconnect (MCS-44)."""

    def get(self, request, request_id):
        context = require_permission(request, "machine.ai.request.read",
                                     "ai_request", str(request_id))
        owned = owned_request(context, request_id)
        if owned.request_type == AiRequest.RequestType.TAX_RAG:
            from .tax_rag import expire_tax_rag
            owned = expire_tax_rag(owned.id)
        return data_response(_request_payload(owned))


class AiRequestResultView(APIView):
    """GET /api/v1/ai/requests/{id}/result (MCS-43): chỉ khi đã COMPLETED."""

    def get(self, request, request_id):
        context = require_permission(request, "machine.ai.result.read",
                                     "ai_request", str(request_id))
        ai_request = owned_request(context, request_id)
        if ai_request.status != AiRequest.Status.COMPLETED:
            raise MachineServiceError("RESULT_NOT_READY",
                                      "Kết quả chưa sẵn sàng.", http_status=409)
        from apps.conversation.models import ConversationMessage

        message = ConversationMessage.objects.filter(
            id=ai_request.result_message_id, request_id=ai_request.id,
            conversation_id=ai_request.conversation_id, role=ConversationMessage.Role.ASSISTANT
        ).prefetch_related("citations").first()
        citations = []
        answer = ai_request.standalone_answer if not ai_request.conversation_id else ""
        if message is not None:
            answer = message.body
            citations = [{
                "index": citation.citation_index,
                "legalRevisionId": str(citation.legal_revision_id)
                if citation.legal_revision_id else None,
                "legalSectionId": str(citation.legal_section_id)
                if citation.legal_section_id else None,
                "citationLabel": citation.citation_label,
                "sourceUrl": citation.source_url,
            } for citation in message.citations.all()]
        if ai_request.request_type == AiRequest.RequestType.CHAT and not answer.strip():
            raise MachineServiceError("RESULT_UNAVAILABLE", "Không có kết quả CHAT đã lưu.", http_status=409)
        from .answer_contract import answer_contract

        validation = None
        if ai_request.request_type in (AiRequest.RequestType.CHAT, AiRequest.RequestType.TAX_RAG):
            validation = ai_request.validations.select_related("evidence_snapshot").order_by(
                "-validated_at", "-id").first()
        return data_response({"requestId": str(ai_request.id), "status": ai_request.status,
                              **answer_contract(ai_request, answer, citations, validation)})


class AiRequestCancelView(APIView):
    """POST /api/v1/ai/requests/{id}/cancel (MCS-46): 202 CANCEL_REQUESTED."""

    def post(self, request, request_id):
        context = require_permission(request, "machine.ai.request.cancel",
                                     "ai_request", str(request_id))
        serializer = CancelAiRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        ai_request = cancel_request(
            context, request_id, serializer.validated_data["expectedVersion"],
            serializer.validated_data["reason"])
        return data_response(_request_payload(ai_request),
                             status.HTTP_202_ACCEPTED)


class AiRequestVerificationView(APIView):
    """GET /api/v1/ai/requests/{id}/verification (MCS-33): báo cáo đã lọc."""

    def get(self, request, request_id):
        context = require_permission(request, "machine.ai.verification.read",
                                     "ai_request", str(request_id))
        ai_request = owned_request(context, request_id)
        validation = ai_request.validations.order_by("-created_at").first()
        if validation is None:
            raise MachineServiceError("RESULT_NOT_READY",
                                      "Chưa có kết quả kiểm định.", http_status=409)
        return data_response({
            "requestId": str(ai_request.id),
            "validationStatus": validation.validation_status,
            "citationCount": validation.citation_count,
            "qualityFlags": validation.quality_flags,
            "validatedAt": validation.validated_at.isoformat()})


class OutboxOpsView(APIView):
    """GET /api/v1/internal/ai/outbox-events?status=PENDING (MCS-39, ops)."""

    def get(self, request):
        require_permission(request, "machine.ai.outbox.monitor")
        events = EventOutbox.objects.all().order_by("-created_at")
        event_status = request.query_params.get("status", "")
        if event_status:
            events = events.filter(status=event_status)
        return list_response([{
            "eventId": str(event.id), "eventType": event.event_type,
            "topic": event.topic, "status": event.status,
            "attemptNo": event.attempt_no,
            "createdAt": event.created_at.isoformat(),
        } for event in events[:parse_limit(request)]], request,
                             total=events.count())


class WorkerClaimDTO(serializers.Serializer):
    requestTypes = serializers.ListField(
        child=serializers.ChoiceField(choices=[AiRequest.RequestType.CHAT]),
        required=False, default=lambda: [AiRequest.RequestType.CHAT], allow_empty=False, max_length=1)


class WorkerLeaseDTO(serializers.Serializer):
    fencingToken = serializers.IntegerField(min_value=1)


class WorkerResultDTO(serializers.Serializer):
    fencingToken = serializers.IntegerField(min_value=1)
    draftAnswer = serializers.CharField(required=False, allow_blank=True, default="", max_length=100000, trim_whitespace=False)
    resultHash = serializers.CharField(required=False, allow_blank=True, default="", max_length=64)
    errorCode = serializers.ChoiceField(required=False, choices=[
        "MODEL_GENERATION_FAILED", "MODEL_OUTPUT_TRUNCATED", "CANCELLED_BY_REQUEST"])

    def validate(self, attrs):
        if bool(attrs.get("errorCode")) == bool(attrs.get("draftAnswer", "").strip()):
            raise serializers.ValidationError("Cần đúng một draftAnswer hoặc errorCode.")
        if attrs.get("errorCode"):
            if attrs.get("resultHash"):
                raise serializers.ValidationError("Failure không có resultHash.")
        else:
            import re
            if not re.fullmatch(r"[0-9a-f]{64}", attrs.get("resultHash", "")):
                raise serializers.ValidationError("Cần SHA-256 resultHash cho kết quả.")
        return attrs


def _worker_identity(request, capability):
    """Danh tính worker từ JWT service account, không tin header client."""
    from apps.common.authorization import require_worker_identity

    return require_worker_identity(request, capability)


def _authorization_unavailable(exc):
    """Map outage Authorization thành 503 fail-closed cho worker endpoint."""
    return MachineServiceError(
        "AUTHORIZATION_UNAVAILABLE",
        "Không revalidate được quyền; thao tác chưa thực hiện.",
        http_status=503)


class WorkerAiClaimView(APIView):
    """POST /api/v1/internal/worker/ai-requests/claim: worker pull request.

    Payload claim chỉ gồm id/loại/prompt cần sinh câu trả lời cho worker đã
    xác minh; không kèm token user hay dữ liệu tenant ngoài phạm vi request.
    """

    def post(self, request):
        identity = _worker_identity(request, "machine.worker.claim")
        from apps.common.authorization import AuthorizationUnavailable

        from .services import claim_ai_request

        serializer = WorkerClaimDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        try:
            ai_request = claim_ai_request(identity.subject, worker_client_id=identity.client_id,
                                          request_types=serializer.validated_data["requestTypes"])
        except AuthorizationUnavailable as exc:
            raise _authorization_unavailable(exc) from exc
        if ai_request is None:
            return data_response({"request": None})
        payload = _request_payload(ai_request)
        payload.update({
            "prompt": ai_request.prompt,
            "effectiveAt": ai_request.effective_at.isoformat()
            if ai_request.effective_at else None,
            "fencingToken": ai_request.fencing_token,
            "leaseExpiresAt": ai_request.lease_expires_at.isoformat()})
        return data_response({"request": payload})


class WorkerAiHeartbeatView(APIView):
    """POST /api/v1/internal/worker/ai-requests/{id}/heartbeat."""

    def post(self, request, request_id):
        identity = _worker_identity(request, "machine.worker.heartbeat")
        serializer = WorkerLeaseDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        from .services import heartbeat_ai_request

        return data_response(heartbeat_ai_request(
            request_id, identity.subject,
            serializer.validated_data["fencingToken"]))


class WorkerAiResultView(APIView):
    """POST /api/v1/internal/worker/ai-requests/{id}/result (MCS-43)."""

    def post(self, request, request_id):
        identity = _worker_identity(request, "machine.worker.result")
        serializer = WorkerResultDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        from apps.common.authorization import AuthorizationUnavailable

        from .services import commit_ai_result, fail_chat_request

        data = serializer.validated_data
        if data.get("errorCode"):
            return data_response(_request_payload(fail_chat_request(
                request_id, identity.subject, data["fencingToken"], data["errorCode"])))
        try:
            ai_request = commit_ai_result(
                request_id, identity.subject, data["fencingToken"],
                data["draftAnswer"], data["resultHash"])
        except AuthorizationUnavailable as exc:
            raise _authorization_unavailable(exc) from exc
        return data_response(_request_payload(ai_request))
