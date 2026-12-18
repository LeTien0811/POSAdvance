package com.posadvance.platform.IdentityProvisioning.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(schema = "identity_provisioning_schema", name = "processed_events", uniqueConstraints = {
        @UniqueConstraint(columnNames = "event_id")
})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProcessedEvents {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private String id;

    @Column(name = "event_id", nullable = false)
    private String eventId;

    @Column(name = "event_type", nullable = false)
    private String eventType;

    @Column(name = "event_version")
    private Integer eventVersion;

    @Column(name = "schema_version")
    private Integer schemaVersion;

    @Column(name = "source_service")
    private String sourceService;

    @Column(name = "aggregate_type")
    private String aggregateType;

    @Column(name = "aggregate_id")
    private String aggregateId;

    @Column(name = "aggregate_version")
    private Long aggregateVersion;

    @Column(name = "event_payload", nullable = false, columnDefinition = "TEXT")
    private String eventPayload;

    @Column(name = "status", nullable = false) // Đổi tên từ eventStatus -> status
    private String status;

    @Column(name = "attempts", nullable = false)
    @Builder.Default
    private int attempts = 1;

    @Column(name = "last_error", columnDefinition = "TEXT") // Đổi tên từ eventError -> last_error
    private String lastError;

    @Column(name = "topic")
    private String topic;

    @Column(name = "partition_id")
    private Integer partitionId;

    @Column(name = "offset_value")
    private Long offsetValue;

    @Column(name = "first_received_at", nullable = false)
    private LocalDateTime firstReceivedAt;

    @Column(name = "last_attempt_at")
    private LocalDateTime lastAttemptAt;

    @Column(name = "processed_at")
    private LocalDateTime processedAt;
}
