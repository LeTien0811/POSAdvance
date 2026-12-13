package com.posadvance.platform.accounting.internal.entity;

import com.posadvance.platform.accounting.internal.enums.InboxEventStatus;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "accounting_inbox_events", schema = "accounting_schema")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AccountingInboxEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "event_id", nullable = false, unique = true, length = 100)
    private String eventId;

    @Column(name = "event_type", nullable = false, length = 100)
    private String eventType;

    @Column(name = "schema_version", nullable = false, length = 20)
    private String schemaVersion = "1.0";

    @Column(name = "source_service", nullable = false, length = 100)
    private String sourceService;

    @Column(name = "aggregate_type", nullable = false, length = 100)
    private String aggregateType;

    @Column(name = "aggregate_id", nullable = false, length = 100)
    private String aggregateId;

    @Column(name = "aggregate_version")
    private Long aggregateVersion;

    @Column(name = "merchant_id", nullable = false, length = 50)
    private String merchantId;

    @Column(name = "store_id", length = 50)
    private String storeId;

    @Column(name = "correlation_id", length = 100)
    private String correlationId;

    @Column(name = "causation_id", length = 100)
    private String causationId;

    @Column(name = "payload_hash", nullable = false, length = 64)
    private String payloadHash;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "raw_payload", nullable = false, columnDefinition = "jsonb")
    private String rawPayload;

    @Column(name = "topic", nullable = false, length = 255)
    private String topic;

    @Column(name = "kafka_partition", nullable = false)
    private int kafkaPartition;

    @Column(name = "kafka_offset", nullable = false)
    private long kafkaOffset;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 50)
    private InboxEventStatus status = InboxEventStatus.RECEIVED;

    @Column(name = "error_category", length = 100)
    private String errorCategory;

    @Column(name = "last_error_message", columnDefinition = "text")
    private String lastErrorMessage;

    @Column(name = "retry_count", nullable = false)
    private int retryCount = 0;

    @Column(name = "max_retries", nullable = false)
    private int maxRetries = 3;

    @Column(name = "lease_until")
    private OffsetDateTime leaseUntil;

    @Column(name = "received_at", nullable = false, updatable = false)
    private OffsetDateTime receivedAt;

    @Column(name = "processed_at")
    private OffsetDateTime processedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public AccountingInboxEvent(String eventId, String eventType, String schemaVersion,
                                String sourceService, String aggregateType, String aggregateId,
                                Long aggregateVersion, String merchantId, String storeId,
                                String correlationId, String causationId, String payloadHash,
                                String rawPayload, String topic, int kafkaPartition, long kafkaOffset) {
        this.eventId = eventId;
        this.eventType = eventType;
        this.schemaVersion = schemaVersion != null ? schemaVersion : "1.0";
        this.sourceService = sourceService;
        this.aggregateType = aggregateType;
        this.aggregateId = aggregateId;
        this.aggregateVersion = aggregateVersion;
        this.merchantId = merchantId;
        this.storeId = storeId;
        this.correlationId = correlationId;
        this.causationId = causationId;
        this.payloadHash = payloadHash;
        this.rawPayload = rawPayload;
        this.topic = topic;
        this.kafkaPartition = kafkaPartition;
        this.kafkaOffset = kafkaOffset;
        this.status = InboxEventStatus.RECEIVED;
        this.receivedAt = OffsetDateTime.now();
        this.createdAt = OffsetDateTime.now();
        this.updatedAt = OffsetDateTime.now();
    }

    public void startProcessing(int leaseMinutes) {
        this.status = InboxEventStatus.PROCESSING;
        this.leaseUntil = OffsetDateTime.now().plusMinutes(leaseMinutes != 0 ? leaseMinutes : 5);
        this.updatedAt = OffsetDateTime.now();
    }

    public void markProcessed() {
        this.status = InboxEventStatus.PROCESSED;
        this.processedAt = OffsetDateTime.now();
        this.leaseUntil = null;
        this.updatedAt = OffsetDateTime.now();
    }

    public void markFailed(String errorCategory, String errorMessage, int leaseMinutes) {
        this.retryCount++;
        this.errorCategory = errorCategory;
        this.lastErrorMessage = errorMessage;
        if (this.retryCount >= this.maxRetries) {
            this.status = InboxEventStatus.PERMANENTLY_FAILED;
            this.leaseUntil = null;
        } else {
            this.status = InboxEventStatus.FAILED;
            this.leaseUntil = OffsetDateTime.now().plusMinutes(leaseMinutes > 0 ? leaseMinutes : 1);
        }
        this.updatedAt = OffsetDateTime.now();
    }

    public void markPermanentlyFailed(String errorCategory, String errorMessage) {
        this.status = InboxEventStatus.PERMANENTLY_FAILED;
        this.errorCategory = errorCategory;
        this.lastErrorMessage = errorMessage;
        this.leaseUntil = null;
        this.updatedAt = OffsetDateTime.now();
    }

    public void markSkipped(String reason) {
        this.status = InboxEventStatus.SKIPPED;
        this.lastErrorMessage = reason;
        this.processedAt = OffsetDateTime.now();
        this.leaseUntil = null;
        this.updatedAt = OffsetDateTime.now();
    }

    public boolean isLeaseExpired() {
        return leaseUntil != null && leaseUntil.isBefore(OffsetDateTime.now());
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = OffsetDateTime.now();
        if (receivedAt == null) receivedAt = OffsetDateTime.now();
        if (updatedAt == null) updatedAt = OffsetDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = OffsetDateTime.now();
    }
}

