"""Dịch vụ conversation: tạo khung, lưu message, lịch sử (MCS-17, 18, 27)."""
from __future__ import annotations

from django.db import transaction

from apps.common.idempotency import actor_scope, create_scoped_resource
from apps.common.authorization import VerifiedContext, owned_scope_filters, scope_allows
from apps.common.errors import MachineServiceError, conflict, not_found
from apps.data_governance.services import record_audit

from .models import (Conversation, ConversationMessage, MessageCitation)


def conversation_visible(context: VerifiedContext, conversation) -> bool:
    """Kiểm phạm vi thuần: owner + scope_allows; khác tenant không hiện."""
    if conversation is None or conversation.status == Conversation.Status.DELETED:
        return False
    if conversation.owner_subject != context.subject:
        return False
    if conversation.purpose == Conversation.Purpose.CHAT:
        return all(getattr(conversation, k) == v for k, v in actor_scope(context).items())
    if not (conversation.group_id or conversation.merchant_id or conversation.store_id):
        return True
    return scope_allows(context, conversation.group_id or None,
                        conversation.merchant_id or None, conversation.store_id or None)


def _owned_conversation(context: VerifiedContext, conversation_id) -> Conversation:
    """Chỉ chủ sở hữu trong đúng phạm vi mới thấy khung; khác tenant trả 404."""
    conversation = Conversation.objects.filter(
        id=conversation_id, owner_subject=context.subject).exclude(
        status=Conversation.Status.DELETED).first()
    if not conversation_visible(context, conversation):
        raise not_found("Không tìm thấy cuộc trò chuyện.")
    return conversation


def conversation_scope_filters(context: VerifiedContext) -> dict:
    return owned_scope_filters(context)


@transaction.atomic
def create_conversation(context: VerifiedContext, purpose: str, title: str,
                        locale: str, idempotency_key: str) -> Conversation:
    """Tạo khung chat (MCS-17); owner/tenant lấy từ ngữ cảnh đã xác minh,
    không nhận ownerUserId/tenantId từ body để tự cấp phạm vi."""
    if purpose not in Conversation.Purpose.values:
        raise MachineServiceError("INVALID_PURPOSE", "purpose không hợp lệ.")
    values = {"title": title or "", "purpose": purpose, "locale": locale or "vi-VN"}
    conversation, created = create_scoped_resource(
        Conversation, context, idempotency_key, values, **values)
    if not created:
        if not conversation_visible(context, conversation):
            raise not_found("Không tìm thấy cuộc trò chuyện.")
        return conversation
    record_audit("conversation.created", actor_subject=context.subject,
                 merchant_id=conversation.merchant_id,
                 resource_type="conversation", resource_id=conversation.id)
    return conversation


@transaction.atomic
def save_user_message(context: VerifiedContext, conversation_id, content: str,
                      client_message_id: str, *, ai_request_id=None) -> ConversationMessage:
    """Lưu USER message idempotent theo clientMessageId (MCS-18).

    Client không tự gửi ASSISTANT/SYSTEM_INTERNAL; generation do
    ai_orchestration điều phối qua POST /api/v1/ai/requests.
    """
    visible = _owned_conversation(context, conversation_id)
    conversation = Conversation.objects.select_for_update().get(id=visible.id)
    if not conversation_visible(context, conversation):
        raise not_found("Không tìm thấy cuộc trò chuyện.")
    if conversation.status == Conversation.Status.ARCHIVED:
        raise conflict("CONVERSATION_ARCHIVED",
                       "Cuộc trò chuyện đã lưu trữ, chỉ đọc lịch sử.")
    if (client_message_id or "").startswith("ai-request:") and (
            ai_request_id is None or client_message_id != "ai-request:" + str(ai_request_id)):
        raise conflict("RESERVED_CLIENT_MESSAGE_ID", "clientMessageId dành riêng cho AI request.")
    if client_message_id:
        existing = conversation.messages.filter(
            client_message_id=client_message_id).first()
        if existing is not None:
            if existing.body != content or existing.request_id != ai_request_id:
                raise conflict("DUPLICATE_CLIENT_MESSAGE_ID",
                               "clientMessageId đã dùng cho nội dung khác.")
            return existing
    next_sequence = (conversation.messages.order_by("-sequence_no")
                     .values_list("sequence_no", flat=True).first() or 0) + 1
    message = ConversationMessage.objects.create(
        conversation=conversation, sequence_no=next_sequence,
        role=ConversationMessage.Role.USER, body=content,
        client_message_id=client_message_id or "", request_id=ai_request_id)
    conversation.save(update_fields=["updated_at"])
    return message


@transaction.atomic
def save_assistant_message(conversation_id, request_id, body: str,
                           citations: list[dict],
                           quality_flags: list | None = None) -> ConversationMessage:
    """Contract nội bộ lưu câu trả lời cuối sau kiểm định (MCS-18/43).

    Một request chỉ có một kết quả cuối: gọi lại trả bản đã lưu, attempt cũ
    không ghi đè bản FINAL.
    """
    conversation = Conversation.objects.select_for_update().filter(id=conversation_id).first()
    if conversation is None or conversation.status == Conversation.Status.DELETED:
        raise not_found("Không tìm thấy cuộc trò chuyện.")
    existing = ConversationMessage.objects.filter(
        conversation=conversation, request_id=request_id, role=ConversationMessage.Role.ASSISTANT).first()
    if existing is not None:
        return existing
    next_sequence = (conversation.messages.order_by("-sequence_no")
                     .values_list("sequence_no", flat=True).first() or 0) + 1
    message = ConversationMessage.objects.create(
        conversation=conversation, sequence_no=next_sequence,
        role=ConversationMessage.Role.ASSISTANT, body=body,
        request_id=request_id, status=ConversationMessage.Status.FINAL,
        quality_flags=quality_flags or [])
    MessageCitation.objects.bulk_create([
        MessageCitation(
            message=message, citation_index=citation.get("index", index),
            legal_revision_id=citation.get("legalRevisionId") or None,
            legal_section_id=citation.get("legalSectionId") or None,
            legal_chunk_id=citation.get("legalChunkId") or None,
            citation_label=citation.get("citationLabel", ""),
            source_url=citation.get("sourceUrl", ""))
        for index, citation in enumerate(citations, start=1)])
    conversation.save(update_fields=["updated_at"])
    return message


def list_messages(context: VerifiedContext, conversation_id, limit: int,
                  cursor: str = "", role: str = "", status_filter: str = ""):
    """Lịch sử message theo sequence (MCS-27); đọc được khi model offline.

    Trả (rows, next_cursor); cursor là sequence_no cuối của trang trước.
    Không trả SYSTEM_INTERNAL/system prompt/trace.
    """
    if role and role not in (ConversationMessage.Role.USER,
                             ConversationMessage.Role.ASSISTANT):
        raise MachineServiceError("INVALID_FILTER", "role không hợp lệ.")
    if status_filter and status_filter not in ConversationMessage.Status.values:
        raise MachineServiceError("INVALID_FILTER", "status không hợp lệ.")
    try:
        after = int(cursor) if cursor else 0
        if after < 0:
            raise ValueError
    except ValueError:
        raise MachineServiceError("INVALID_CURSOR", "cursor không hợp lệ.")
    conversation = _owned_conversation(context, conversation_id)
    qs = (conversation.messages.exclude(
        role=ConversationMessage.Role.SYSTEM_INTERNAL)
        .filter(sequence_no__gt=after).prefetch_related("citations")
        .order_by("sequence_no"))
    if role:
        qs = qs.filter(role=role)
    if status_filter:
        qs = qs.filter(status=status_filter)
    rows = list(qs[:limit + 1])
    next_cursor = str(rows[limit - 1].sequence_no) if len(rows) > limit else None
    return rows[:limit], next_cursor

# --- v1.1 GET list/detail + archive (DEC-18, BUG-007) ---
import base64 as _base64


def list_conversations(context, status_filter="", purpose="", cursor="",
                       limit=20):
    """Danh sách khung chat trong phạm vi; lịch sử vẫn đọc khi model offline."""
    if status_filter and status_filter not in Conversation.Status.values:
        raise MachineServiceError("INVALID_FILTER", "status không hợp lệ.")
    if purpose and purpose not in Conversation.Purpose.values:
        raise MachineServiceError("INVALID_FILTER", "purpose không hợp lệ.")
    try:
        offset = int(_base64.urlsafe_b64decode(cursor.encode()).decode()) if cursor else 0
        if offset < 0:
            raise ValueError
    except Exception:
        raise MachineServiceError("INVALID_CURSOR", "cursor không hợp lệ.")
    from django.db.models import Q
    qs = (Conversation.objects.filter(**conversation_scope_filters(context))
          .filter(~Q(purpose=Conversation.Purpose.CHAT) | Q(**actor_scope(context)))
          .exclude(status=Conversation.Status.DELETED)
          .order_by("-updated_at", "-id"))
    if status_filter:
        qs = qs.filter(status=status_filter)
    if purpose:
        qs = qs.filter(purpose=purpose)
    rows = list(qs[offset:offset + limit + 1])
    next_cursor = (_base64.urlsafe_b64encode(str(offset + limit).encode()).decode()
                   if len(rows) > limit else None)
    visible = [c for c in rows[:limit] if conversation_visible(context, c)]
    return visible, next_cursor


def get_conversation(context, conversation_id):
    """Chi tiết khung chat; khác tenant trả 404."""
    return _owned_conversation(context, conversation_id)


def apply_archive(conversation) -> bool:
    """Chuyển trạng thái lưu trữ thuần: True nếu vừa đổi, False nếu đã archive."""
    if conversation.status == Conversation.Status.ARCHIVED:
        return False
    if conversation.status == Conversation.Status.DELETED:
        raise not_found("Không tìm thấy cuộc trò chuyện.")
    conversation.status = Conversation.Status.ARCHIVED
    return True


@transaction.atomic
def archive_conversation(context, conversation_id):
    """Lưu trữ khung chat (DEC-18): idempotent, lịch sử vẫn đọc được,
    không nhận message mới; khác tenant trả 404."""
    visible = _owned_conversation(context, conversation_id)
    conversation = Conversation.objects.select_for_update().get(id=visible.id)
    if not conversation_visible(context, conversation):
        raise not_found("Không tìm thấy cuộc trò chuyện.")
    if apply_archive(conversation):
        conversation.save(update_fields=["status", "updated_at"])
        record_audit("conversation.archived", actor_subject=context.subject,
                     merchant_id=conversation.merchant_id,
                     resource_type="conversation", resource_id=conversation.id)
    return conversation
