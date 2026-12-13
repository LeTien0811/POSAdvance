"""API conversation (MCS-17, 18, 27) theo Contract v1."""
from rest_framework import serializers, status
from rest_framework.views import APIView

from apps.common.authorization import require_permission
from apps.common.responses import (data_response, list_response,
                                   parse_limit)

from .services import (archive_conversation, create_conversation,
                       get_conversation, list_conversations, list_messages,
                       save_user_message)


class CreateConversationRequestDTO(serializers.Serializer):
    purpose = serializers.CharField(required=False, default="CHAT")
    title = serializers.CharField(required=False, allow_blank=True, default="")
    locale = serializers.CharField(required=False, default="vi-VN")


class CreateMessageRequestDTO(serializers.Serializer):
    content = serializers.CharField(max_length=20000)
    clientMessageId = serializers.CharField(required=False, allow_blank=True, default="")


def _message_payload(message) -> dict:
    return {
        "messageId": str(message.id), "conversationId": str(message.conversation_id),
        "role": message.role, "content": message.body,
        "status": message.status, "sequenceNo": message.sequence_no,
        "createdAt": message.created_at.isoformat(),
        "citations": [{
            "index": citation.citation_index,
            "legalRevisionId": str(citation.legal_revision_id)
            if citation.legal_revision_id else None,
            "legalSectionId": str(citation.legal_section_id)
            if citation.legal_section_id else None,
            "citationLabel": citation.citation_label,
            "sourceUrl": citation.source_url,
        } for citation in message.citations.all()],
    }


def _conversation_payload(conversation) -> dict:
    """Payload khung chat không chứa tenant nội bộ thừa."""
    return {"conversationId": str(conversation.id),
            "title": conversation.title, "purpose": conversation.purpose,
            "locale": conversation.locale, "status": conversation.status,
            "createdAt": conversation.created_at.isoformat(),
            "updatedAt": conversation.updated_at.isoformat()}


class ConversationListView(APIView):
    """POST/GET /api/v1/conversations (MCS-17, v1.1 BUG-007)."""

    def get(self, request):
        context = require_permission(request, "machine.conversation.read")
        rows, next_cursor = list_conversations(
            context, request.query_params.get("status", ""),
            request.query_params.get("purpose", ""),
            request.query_params.get("cursor", ""), parse_limit(request))
        return list_response([_conversation_payload(c) for c in rows], request,
                             next_cursor=next_cursor)

    def post(self, request):
        context = require_permission(request, "machine.conversation.create")
        serializer = CreateConversationRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        conversation = create_conversation(
            context, data["purpose"], data["title"], data["locale"],
            request.headers.get("Idempotency-Key", ""))
        return data_response({
            "conversationId": str(conversation.id), "title": conversation.title,
            "status": conversation.status,
            "createdAt": conversation.created_at.isoformat()},
            status.HTTP_201_CREATED)


class ConversationMessageView(APIView):
    """POST/GET /api/v1/conversations/{id}/messages (MCS-18, MCS-27)."""

    def post(self, request, conversation_id):
        context = require_permission(request, "machine.conversation.message.create",
                                     "conversation", str(conversation_id))
        serializer = CreateMessageRequestDTO(data=request.data)
        serializer.is_valid(raise_exception=True)
        message = save_user_message(
            context, conversation_id, serializer.validated_data["content"],
            serializer.validated_data["clientMessageId"])
        return data_response(_message_payload(message), status.HTTP_201_CREATED)

    def get(self, request, conversation_id):
        context = require_permission(request, "machine.conversation.read",
                                     "conversation", str(conversation_id))
        messages, next_cursor = list_messages(
            context, conversation_id, parse_limit(request),
            request.query_params.get("cursor", ""),
            request.query_params.get("role", ""),
            request.query_params.get("status", ""))
        return list_response([_message_payload(m) for m in messages], request,
                             next_cursor=next_cursor)

class ConversationDetailView(APIView):
    """GET /api/v1/conversations/{id} (v1.1); đọc khi model offline."""

    def get(self, request, conversation_id):
        context = require_permission(request, "machine.conversation.read",
                                     "conversation", str(conversation_id))
        return data_response(_conversation_payload(
            get_conversation(context, conversation_id)))


class ConversationArchiveView(APIView):
    """POST /api/v1/conversations/{id}/archive (DEC-18): idempotent."""

    def post(self, request, conversation_id):
        context = require_permission(request, "machine.conversation.archive",
                                     "conversation", str(conversation_id))
        return data_response(_conversation_payload(
            archive_conversation(context, conversation_id)))
