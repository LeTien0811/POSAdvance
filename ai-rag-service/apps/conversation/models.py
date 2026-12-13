"""Schema conversation: khung chat, message, citation (MCS-17, 18, 27).

Client chỉ tạo USER message; ASSISTANT message chỉ lưu qua contract nội bộ
sau khi ai_orchestration kiểm định xong. Module này không chạy LLM.
"""
from django.db import models

from apps.common.models import UuidModel


class Conversation(UuidModel):
    """Khung trò chuyện gắn owner + phạm vi merchant/group đã xác minh."""

    class Purpose(models.TextChoices):
        CHAT = "CHAT"
        TAX_QA = "TAX_QA"
        DOCUMENT = "DOCUMENT"

    class Status(models.TextChoices):
        ACTIVE = "ACTIVE"
        ARCHIVED = "ARCHIVED"
        DELETED = "DELETED"

    owner_subject = models.CharField(max_length=256, db_index=True)
    group_id = models.CharField(max_length=128, blank=True)
    merchant_id = models.CharField(max_length=128, blank=True, db_index=True)
    store_id = models.CharField(max_length=128, blank=True)
    title = models.CharField(max_length=256, blank=True)
    purpose = models.CharField(max_length=16, choices=Purpose.choices,
                               default=Purpose.CHAT)
    locale = models.CharField(max_length=16, default="vi-VN")
    status = models.CharField(max_length=16, choices=Status.choices,
                              default=Status.ACTIVE)
    idempotency_key = models.CharField(max_length=256, blank=True)
    payload_hash = models.CharField(max_length=64, blank=True)

    class Meta:
        constraints = [models.UniqueConstraint(
            fields=["owner_subject", "group_id", "merchant_id", "store_id",
                    "idempotency_key"],
            condition=models.Q(idempotency_key__gt=""),
            name="uniq_conversation_owner_idempotency")]


class ConversationParticipant(UuidModel):
    """Người tham gia khung chat (phục vụ chia sẻ tương lai, chưa chốt policy)."""

    conversation = models.ForeignKey(Conversation, on_delete=models.CASCADE,
                                     related_name="participants")
    subject = models.CharField(max_length=256)
    role = models.CharField(max_length=32, default="OWNER")


class ConversationMessage(UuidModel):
    """Một message theo sequence; kết quả cuối duy nhất theo request + role."""

    class Role(models.TextChoices):
        USER = "USER"
        ASSISTANT = "ASSISTANT"
        SYSTEM_INTERNAL = "SYSTEM_INTERNAL"

    class Status(models.TextChoices):
        SAVED = "SAVED"
        PENDING = "PENDING"
        FINAL = "FINAL"
        FAILED = "FAILED"

    conversation = models.ForeignKey(Conversation, on_delete=models.CASCADE,
                                     related_name="messages")
    sequence_no = models.PositiveIntegerField()
    role = models.CharField(max_length=16, choices=Role.choices)
    body = models.TextField()
    client_message_id = models.CharField(max_length=256, blank=True)
    request_id = models.UUIDField(null=True, blank=True, db_index=True)
    status = models.CharField(max_length=16, choices=Status.choices,
                              default=Status.SAVED)
    quality_flags = models.JSONField(default=list)

    class Meta:
        ordering = ["conversation_id", "sequence_no"]
        constraints = [
            models.UniqueConstraint(fields=["conversation", "sequence_no"],
                                    name="uniq_message_sequence"),
            models.UniqueConstraint(
                fields=["conversation", "client_message_id"],
                condition=models.Q(client_message_id__gt=""),
                name="uniq_message_client_id"),
        ]


class MessageCitation(UuidModel):
    """Tham chiếu citation của message hoàn tất về section/revision pháp lý."""

    message = models.ForeignKey(ConversationMessage, on_delete=models.CASCADE,
                                related_name="citations")
    citation_index = models.PositiveIntegerField()
    legal_revision_id = models.UUIDField(null=True, blank=True)
    legal_section_id = models.UUIDField(null=True, blank=True)
    legal_chunk_id = models.UUIDField(null=True, blank=True)
    citation_label = models.CharField(max_length=256, blank=True)
    source_url = models.CharField(max_length=1024, blank=True)
