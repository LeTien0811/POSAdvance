package com.posadvance.platform.accounting.internal.entity;

import com.posadvance.platform.accounting.internal.enums.QuarantineReason;
import com.posadvance.platform.accounting.internal.enums.RedriveStatus;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "accounting_quarantine_events", schema = "accounting_schema")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AccountingQuarantineEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "quarantine_key", nullable = false, unique = true, length = 255)
    private String quarantineKey;

    @Column(name = "topic", nullable = false, length = 255)
    private String topic;

    @Column(name = "kafka_partition", nullable = false)
    private int kafkaPartition;

    @Column(name = "kafka_offset", nullable = false)
    private long kafkaOffset;

    @Column(name = "raw_message", nullable = false, columnDefinition = "text")
    private String rawMessage;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason", nullable = false, length = 100)
    private QuarantineReason reason;

    @Column(name = "error_details", columnDefinition = "text")
    private String errorDetails;

    @Column(name = "merchant_id", length = 50)
    private String merchantId;

    @Column(name = "quarantined_at", nullable = false, updatable = false)
    private OffsetDateTime quarantinedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "redrive_status", nullable = false, length = 50)
    private RedriveStatus redriveStatus = RedriveStatus.QUARANTINED;

    @Column(name = "resolved_at")
    private OffsetDateTime resolvedAt;

    @Column(name = "resolved_by", length = 100)
    private String resolvedBy;

    public AccountingQuarantineEvent(String quarantineKey, String topic, int kafkaPartition,
                                   long kafkaOffset, String rawMessage, QuarantineReason reason,
                                   String errorDetails, String merchantId) {
        this.quarantineKey = quarantineKey;
        this.topic = topic;
        this.kafkaPartition = kafkaPartition;
        this.kafkaOffset = kafkaOffset;
        this.rawMessage = rawMessage;
        this.reason = reason;
        this.errorDetails = errorDetails;
        this.merchantId = merchantId;
        this.redriveStatus = RedriveStatus.QUARANTINED;
        this.quarantinedAt = OffsetDateTime.now();
    }

    public void markResolved(String resolvedBy) {
        this.redriveStatus = RedriveStatus.RESOLVED;
        this.resolvedBy = resolvedBy;
        this.resolvedAt = OffsetDateTime.now();
    }

    public void markDiscarded(String resolvedBy) {
        this.redriveStatus = RedriveStatus.DISCARDED;
        this.resolvedBy = resolvedBy;
        this.resolvedAt = OffsetDateTime.now();
    }

    @PrePersist
    protected void onCreate() {
        if (quarantinedAt == null) quarantinedAt = OffsetDateTime.now();
    }
}

