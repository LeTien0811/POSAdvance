"""Schema ai_orchestration: AI request, stage, outbox/inbox, evidence,
validation, delivery (MCS-24, 33, 38–41, 43, 44, 46).

Module này điều phối, không sở hữu vector pháp lý/GPU lease/message cuối:
evidence chỉ giữ tham chiếu + hash, câu trả lời cuối lưu ở conversation.
"""
from django.db import models

from apps.common.models import UuidModel


class AiRequest(UuidModel):
    """Một yêu cầu AI đã nhận; DB là bản chuẩn trạng thái, socket chỉ thông báo."""

    class RequestType(models.TextChoices):
        CHAT = "CHAT"
        TAX_RAG = "TAX_RAG"
        DOCUMENT = "DOCUMENT"
        ANALYSIS = "ANALYSIS"

    class Status(models.TextChoices):
        ACCEPTED = "ACCEPTED"
        ROUTED = "ROUTED"
        CPU_RUNNING = "CPU_RUNNING"
        GPU_READY = "GPU_READY"
        GPU_RUNNING = "GPU_RUNNING"
        VERIFYING = "VERIFYING"
        COMPLETED = "COMPLETED"
        NEEDS_REVIEW = "NEEDS_REVIEW"
        FAILED = "FAILED"
        CANCEL_REQUESTED = "CANCEL_REQUESTED"
        CANCELLED = "CANCELLED"
        TIMED_OUT = "TIMED_OUT"

    conversation_id = models.UUIDField(null=True, blank=True, db_index=True)
    owner_subject = models.CharField(max_length=256, db_index=True)
    group_id = models.CharField(max_length=128, blank=True)
    merchant_id = models.CharField(max_length=128, blank=True, db_index=True)
    store_id = models.CharField(max_length=128, blank=True)
    request_type = models.CharField(max_length=16, choices=RequestType.choices)
    prompt = models.TextField()
    effective_at = models.DateField(null=True, blank=True)
    context = models.JSONField(default=dict)
    status = models.CharField(max_length=32, choices=Status.choices,
                              default=Status.ACCEPTED, db_index=True)
    idempotency_key = models.CharField(max_length=256, blank=True)
    payload_hash = models.CharField(max_length=64, blank=True)
    rule_bundle_id = models.UUIDField(null=True, blank=True)
    rule_bundle_version = models.PositiveIntegerField(null=True, blank=True)
    index_release_id = models.UUIDField(null=True, blank=True)
    result_message_id = models.UUIDField(null=True, blank=True)
    # Core-issued narrow proof, private to cloud; never expose in API/outbox/worker payload.
    chat_delegation = models.TextField(blank=True, default="")
    # Standalone CHAT retains a final answer even without a conversation.
    standalone_answer = models.TextField(blank=True, default="")
    error_code = models.CharField(max_length=128, blank=True)
    # Lease worker local + fencing token (DEC-16): claim lại sau hết hạn
    # tăng token, completion muộn của worker cũ bị từ chối.
    claimed_by_worker = models.CharField(max_length=256, blank=True,
                                         db_index=True)
    lease_expires_at = models.DateTimeField(null=True, blank=True)
    fencing_token = models.PositiveBigIntegerField(default=0)
    heartbeat_at = models.DateTimeField(null=True, blank=True)
    result_hash = models.CharField(max_length=64, blank=True)
    published_at = models.DateTimeField(null=True, blank=True)
    version = models.PositiveIntegerField(default=1)
    deadline_at = models.DateTimeField(null=True, blank=True)

    class Meta:
        constraints = [models.UniqueConstraint(
            fields=["owner_subject", "group_id", "merchant_id", "store_id",
                    "idempotency_key"],
            condition=models.Q(idempotency_key__gt=""),
            name="uniq_ai_request_idempotency")]


class AiRequestStage(UuidModel):
    """Một bước xử lý có checkpoint; replay không tạo stage trùng."""

    class Stage(models.TextChoices):
        ROUTE = "ROUTE"
        EMBED = "EMBED"
        RETRIEVE = "RETRIEVE"
        RERANK = "RERANK"
        GENERATE = "GENERATE"
        VERIFY = "VERIFY"

    class Status(models.TextChoices):
        PENDING = "PENDING"
        RUNNING = "RUNNING"
        SUCCEEDED = "SUCCEEDED"
        FAILED = "FAILED"
        SKIPPED = "SKIPPED"

    request = models.ForeignKey(AiRequest, on_delete=models.CASCADE,
                                related_name="stages")
    stage = models.CharField(max_length=16, choices=Stage.choices)
    status = models.CharField(max_length=16, choices=Status.choices,
                              default=Status.PENDING)
    attempt_no = models.PositiveIntegerField(default=0)
    checkpoint = models.JSONField(default=dict)
    error_code = models.CharField(max_length=128, blank=True)
    started_at = models.DateTimeField(null=True, blank=True)
    finished_at = models.DateTimeField(null=True, blank=True)

    class Meta:
        constraints = [models.UniqueConstraint(
            fields=["request", "stage"], name="uniq_ai_request_stage")]


class EventOutbox(UuidModel):
    """Transactional Outbox: ghi cùng transaction với thay đổi nghiệp vụ,
    relay phát Kafka at-least-once, chỉ SENT sau broker ack (MCS-39)."""

    class Status(models.TextChoices):
        PENDING = "PENDING"
        SENT = "SENT"
        RETRY_SCHEDULED = "RETRY_SCHEDULED"
        QUARANTINED = "QUARANTINED"
        DEAD_LETTER = "DEAD_LETTER"

    event_type = models.CharField(max_length=128, db_index=True)
    topic = models.CharField(max_length=256)
    aggregate_id = models.CharField(max_length=256, db_index=True)
    aggregate_version = models.PositiveIntegerField(default=1)
    schema_version = models.PositiveIntegerField(default=1)
    payload = models.JSONField(default=dict)  # Tối thiểu: không JWT/prompt/PII.
    status = models.CharField(max_length=32, choices=Status.choices,
                              default=Status.PENDING, db_index=True)
    attempt_no = models.PositiveIntegerField(default=0)
    max_attempts = models.PositiveIntegerField(default=8)
    last_error_code = models.CharField(max_length=128, blank=True)
    claimed_by = models.CharField(max_length=256, blank=True)
    next_retry_at = models.DateTimeField(null=True, blank=True)
    sent_at = models.DateTimeField(null=True, blank=True)
    lease_expires_at = models.DateTimeField(null=True, blank=True)


class EventInbox(UuidModel):
    """Inbox dedupe cho consumer: unique event + consumer group (MCS-40/45)."""

    event_id = models.CharField(max_length=256)
    consumer_group = models.CharField(max_length=128)
    topic = models.CharField(max_length=256, blank=True)
    schema_version = models.PositiveIntegerField(default=1)
    payload_hash = models.CharField(max_length=64, blank=True)
    processed_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        constraints = [models.UniqueConstraint(
            fields=["event_id", "consumer_group"], name="uniq_event_inbox")]


class EvidenceSnapshot(UuidModel):
    """Ảnh chụp bằng chứng tại thời điểm truy xuất: chunk id + hash + release.

    Pin index release/corpus hash/rule revision để kiểm định lại được và
    không reuse checkpoint khi scope/corpus/rule đã đổi (MCS-41).
    """

    request = models.ForeignKey(AiRequest, on_delete=models.CASCADE,
                                related_name="evidence_snapshots")
    index_release_id = models.UUIDField(null=True, blank=True)
    corpus_hash = models.CharField(max_length=64, blank=True)
    rule_bundle_version = models.PositiveIntegerField(null=True, blank=True)
    merchant_id = models.CharField(max_length=128, blank=True)
    items = models.JSONField(default=list)  # [{chunkId, revisionId, sectionId, hash, score}]


class AiAnswerValidation(UuidModel):
    """Kết quả kiểm định trích dẫn/câu trả lời (MCS-33/43)."""

    class ValidationStatus(models.TextChoices):
        PASS = "PASS"
        FAIL = "FAIL"
        INSUFFICIENT_EVIDENCE = "INSUFFICIENT_EVIDENCE"
        NEEDS_REVIEW = "NEEDS_REVIEW"

    request = models.ForeignKey(AiRequest, on_delete=models.CASCADE,
                                related_name="validations")
    generation_ref = models.CharField(max_length=256, blank=True)
    evidence_snapshot = models.ForeignKey(
        EvidenceSnapshot, on_delete=models.PROTECT, null=True, blank=True,
        related_name="validations")
    validation_status = models.CharField(max_length=32,
                                         choices=ValidationStatus.choices)
    citation_count = models.PositiveIntegerField(default=0)
    quality_flags = models.JSONField(default=list)
    validated_at = models.DateTimeField(auto_now_add=True)


class AiDeliveryEvent(UuidModel):
    """Sự kiện trạng thái để reconnect/polling; chỉ status + resultRef (MCS-44)."""

    request = models.ForeignKey(AiRequest, on_delete=models.CASCADE,
                                related_name="delivery_events")
    status = models.CharField(max_length=32)
    result_ref = models.CharField(max_length=256, blank=True)
    version = models.PositiveIntegerField()


class BusinessFactSnapshot(UuidModel):
    """Ảnh chụp Business Facts từ Core tại thời điểm execute (DEC-20).

    Giữ provenance/asOf và trạng thái MISSING nguyên vẹn; số thiếu không
    bao giờ thành 0. Snapshot là bằng chứng kiểm định, không phải nguồn số
    chính thức thay Core.
    """

    request = models.ForeignKey(AiRequest, on_delete=models.CASCADE,
                                related_name="business_fact_snapshots")
    merchant_id = models.CharField(max_length=128, blank=True, db_index=True)
    as_of = models.DateField(null=True, blank=True)
    facts = models.JSONField(default=list)
    fetched_by_subject = models.CharField(max_length=256, blank=True)
