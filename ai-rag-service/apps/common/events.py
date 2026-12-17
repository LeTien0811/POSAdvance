"""Cổng phát sự kiện Kafka và test double ghi nhớ trong bộ nhớ.

Transactional Outbox/Inbox nằm ở ai_orchestration; module này chỉ định nghĩa
interface publisher để worker relay dùng, tránh khóa cứng một thư viện Kafka.
Không claim exactly-once giữa Kafka và PostgreSQL (at-least-once + dedupe).
"""
from __future__ import annotations

from typing import Protocol


class EventPublisher(Protocol):
    """Phát một sự kiện đã commit trong outbox; ném lỗi nếu broker chưa ack."""

    def publish(self, topic: str, event_id: str, payload: dict) -> None:
        ...


class PublisherNotConfigured(Exception):
    """Chưa cấu hình Kafka: relay phải retry, không đánh dấu SENT giả."""


class InMemoryEventPublisher:
    """TEST DOUBLE: ghi sự kiện vào bộ nhớ cho unit test, không phải Kafka thật."""

    def __init__(self):
        self.published: list[tuple[str, str, dict]] = []

    def publish(self, topic: str, event_id: str, payload: dict) -> None:
        self.published.append((topic, event_id, payload))


class KafkaEventPublisher:
    """Adapter Kafka qua confluent-kafka (dependency tùy chọn, chưa cài/chạy).

    Chỉ đánh dấu outbox SENT sau khi broker ack (delivery callback thành công).
    Tên topic/schema registry là BLOCKED_DECISION chờ chốt với hạ tầng.
    """

    def __init__(self, bootstrap_servers: str):
        if not bootstrap_servers:
            raise PublisherNotConfigured("Chưa cấu hình KAFKA_BOOTSTRAP_SERVERS")
        self.bootstrap_servers = bootstrap_servers
        self._producer = None

    def _get_producer(self):
        if self._producer is None:
            try:
                from confluent_kafka import Producer
            except ImportError as exc:
                raise PublisherNotConfigured(
                    "Thiếu thư viện confluent-kafka (dependency tùy chọn)") from exc
            self._producer = Producer({"bootstrap.servers": self.bootstrap_servers,
                                       "enable.idempotence": True})
        return self._producer

    def publish(self, topic: str, event_id: str, payload: dict) -> None:
        import json

        producer = self._get_producer()
        delivered = {}

        def _on_delivery(error, _message):
            delivered["error"] = error

        producer.produce(topic, key=event_id.encode(),
                         value=json.dumps(payload).encode(),
                         callback=_on_delivery)
        remaining = producer.flush(timeout=10)
        if remaining or "error" not in delivered or delivered["error"] is not None:
            raise PublisherNotConfigured(f"Kafka không ack sự kiện {event_id}")


# --- Contract sự kiện Kafka nội bộ cloud (DEC-16, MCS-39/45) ---
# Kafka chỉ ở trong cloud; worker local không chạm broker/DB. Envelope dưới
# đây là contract tầng service: schema có version, dedupe bằng eventId,
# retry có trần rồi DLQ. Tên topic/ACL/schema registry do hạ tầng chốt.

SUPPORTED_SCHEMA_VERSIONS = frozenset({1})
# Khóa tuyệt đối không được vào payload sự kiện (token/prompt/PII/answer).
FORBIDDEN_PAYLOAD_KEYS = frozenset({
    "token", "bearerToken", "authorization", "prompt", "answer",
    "password", "secret", "apiKey"})


class EventContractError(Exception):
    """Envelope sai contract: quarantine/DLQ, không retry vô hạn."""


def build_event_envelope(event_id: str, event_type: str, aggregate_id: str,
                         aggregate_version: int, payload: dict | None = None,
                         schema_version: int = 1,
                         correlation_id: str = "") -> dict:
    """Dựng envelope canonical; payload chỉ chứa id/trạng thái tối thiểu."""
    body = dict(payload or {})
    forbidden = FORBIDDEN_PAYLOAD_KEYS.intersection(body)
    if forbidden:
        raise EventContractError(
            f"Payload sự kiện chứa khóa cấm: {sorted(forbidden)}")
    if schema_version not in SUPPORTED_SCHEMA_VERSIONS:
        raise EventContractError(f"schemaVersion chưa hỗ trợ: {schema_version}")
    return {"eventId": str(event_id), "eventType": event_type,
            "schemaVersion": schema_version,
            "aggregateId": str(aggregate_id),
            "aggregateVersion": int(aggregate_version),
            "correlationId": correlation_id or str(event_id),
            "payload": body}


def validate_event_envelope(envelope: dict) -> dict:
    """Kiểm envelope phía consumer trước dedupe/xử lý; sai là DLQ."""
    if not isinstance(envelope, dict):
        raise EventContractError("Envelope không phải object")
    for field_name in ("eventId", "eventType", "aggregateId"):
        if not str(envelope.get(field_name) or ""):
            raise EventContractError(f"Envelope thiếu {field_name}")
    if envelope.get("schemaVersion") not in SUPPORTED_SCHEMA_VERSIONS:
        raise EventContractError("schemaVersion không được hỗ trợ")
    payload = envelope.get("payload") or {}
    if not isinstance(payload, dict):
        raise EventContractError("payload không phải object")
    if FORBIDDEN_PAYLOAD_KEYS.intersection(payload):
        raise EventContractError("Payload sự kiện chứa khóa cấm")
    return envelope


def event_retry_delay_seconds(attempt_no: int, base_seconds: float = 5.0,
                              cap_seconds: float = 300.0) -> float:
    """Backoff mũ có trần cho outbox/consumer retry (giá trị DEC-19)."""
    return min(cap_seconds, base_seconds * (2 ** max(0, attempt_no - 1)))


def should_dead_letter(attempt_no: int, max_attempts: int) -> bool:
    """Hết lượt retry thì vào DLQ chờ operator replay có duyệt (MCS-45)."""
    return attempt_no >= max(1, max_attempts)
