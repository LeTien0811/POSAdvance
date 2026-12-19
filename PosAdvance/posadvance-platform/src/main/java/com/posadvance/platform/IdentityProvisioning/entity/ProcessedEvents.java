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

    // Mã tường minh thay phần Lombok sinh tự động để biên dịch ổn định.
    public ProcessedEvents() {}
    public ProcessedEvents(String id, String eventId, String eventType, Integer eventVersion, Integer schemaVersion, String sourceService, String aggregateType, String aggregateId, Long aggregateVersion, String eventPayload, String status, int attempts, String lastError, String topic, Integer partitionId, Long offsetValue, LocalDateTime firstReceivedAt, LocalDateTime lastAttemptAt, LocalDateTime processedAt) {
        this.id = id;
        this.eventId = eventId;
        this.eventType = eventType;
        this.eventVersion = eventVersion;
        this.schemaVersion = schemaVersion;
        this.sourceService = sourceService;
        this.aggregateType = aggregateType;
        this.aggregateId = aggregateId;
        this.aggregateVersion = aggregateVersion;
        this.eventPayload = eventPayload;
        this.status = status;
        this.attempts = attempts;
        this.lastError = lastError;
        this.topic = topic;
        this.partitionId = partitionId;
        this.offsetValue = offsetValue;
        this.firstReceivedAt = firstReceivedAt;
        this.lastAttemptAt = lastAttemptAt;
        this.processedAt = processedAt;
    }
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getEventId() { return eventId; }
    public void setEventId(String eventId) { this.eventId = eventId; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public Integer getEventVersion() { return eventVersion; }
    public void setEventVersion(Integer eventVersion) { this.eventVersion = eventVersion; }
    public Integer getSchemaVersion() { return schemaVersion; }
    public void setSchemaVersion(Integer schemaVersion) { this.schemaVersion = schemaVersion; }
    public String getSourceService() { return sourceService; }
    public void setSourceService(String sourceService) { this.sourceService = sourceService; }
    public String getAggregateType() { return aggregateType; }
    public void setAggregateType(String aggregateType) { this.aggregateType = aggregateType; }
    public String getAggregateId() { return aggregateId; }
    public void setAggregateId(String aggregateId) { this.aggregateId = aggregateId; }
    public Long getAggregateVersion() { return aggregateVersion; }
    public void setAggregateVersion(Long aggregateVersion) { this.aggregateVersion = aggregateVersion; }
    public String getEventPayload() { return eventPayload; }
    public void setEventPayload(String eventPayload) { this.eventPayload = eventPayload; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public int getAttempts() { return attempts; }
    public void setAttempts(int attempts) { this.attempts = attempts; }
    public String getLastError() { return lastError; }
    public void setLastError(String lastError) { this.lastError = lastError; }
    public String getTopic() { return topic; }
    public void setTopic(String topic) { this.topic = topic; }
    public Integer getPartitionId() { return partitionId; }
    public void setPartitionId(Integer partitionId) { this.partitionId = partitionId; }
    public Long getOffsetValue() { return offsetValue; }
    public void setOffsetValue(Long offsetValue) { this.offsetValue = offsetValue; }
    public LocalDateTime getFirstReceivedAt() { return firstReceivedAt; }
    public void setFirstReceivedAt(LocalDateTime firstReceivedAt) { this.firstReceivedAt = firstReceivedAt; }
    public LocalDateTime getLastAttemptAt() { return lastAttemptAt; }
    public void setLastAttemptAt(LocalDateTime lastAttemptAt) { this.lastAttemptAt = lastAttemptAt; }
    public LocalDateTime getProcessedAt() { return processedAt; }
    public void setProcessedAt(LocalDateTime processedAt) { this.processedAt = processedAt; }
    public static ProcessedEventsBuilder builder() { return new ProcessedEventsBuilder(); }

    public static class ProcessedEventsBuilder {
        private String id;
        private String eventId;
        private String eventType;
        private Integer eventVersion;
        private Integer schemaVersion;
        private String sourceService;
        private String aggregateType;
        private String aggregateId;
        private Long aggregateVersion;
        private String eventPayload;
        private String status;
        private int attempts = 1;
        private String lastError;
        private String topic;
        private Integer partitionId;
        private Long offsetValue;
        private LocalDateTime firstReceivedAt;
        private LocalDateTime lastAttemptAt;
        private LocalDateTime processedAt;
        public ProcessedEventsBuilder id(String id) { this.id = id; return this; }
        public ProcessedEventsBuilder eventId(String eventId) { this.eventId = eventId; return this; }
        public ProcessedEventsBuilder eventType(String eventType) { this.eventType = eventType; return this; }
        public ProcessedEventsBuilder eventVersion(Integer eventVersion) { this.eventVersion = eventVersion; return this; }
        public ProcessedEventsBuilder schemaVersion(Integer schemaVersion) { this.schemaVersion = schemaVersion; return this; }
        public ProcessedEventsBuilder sourceService(String sourceService) { this.sourceService = sourceService; return this; }
        public ProcessedEventsBuilder aggregateType(String aggregateType) { this.aggregateType = aggregateType; return this; }
        public ProcessedEventsBuilder aggregateId(String aggregateId) { this.aggregateId = aggregateId; return this; }
        public ProcessedEventsBuilder aggregateVersion(Long aggregateVersion) { this.aggregateVersion = aggregateVersion; return this; }
        public ProcessedEventsBuilder eventPayload(String eventPayload) { this.eventPayload = eventPayload; return this; }
        public ProcessedEventsBuilder status(String status) { this.status = status; return this; }
        public ProcessedEventsBuilder attempts(int attempts) { this.attempts = attempts; return this; }
        public ProcessedEventsBuilder lastError(String lastError) { this.lastError = lastError; return this; }
        public ProcessedEventsBuilder topic(String topic) { this.topic = topic; return this; }
        public ProcessedEventsBuilder partitionId(Integer partitionId) { this.partitionId = partitionId; return this; }
        public ProcessedEventsBuilder offsetValue(Long offsetValue) { this.offsetValue = offsetValue; return this; }
        public ProcessedEventsBuilder firstReceivedAt(LocalDateTime firstReceivedAt) { this.firstReceivedAt = firstReceivedAt; return this; }
        public ProcessedEventsBuilder lastAttemptAt(LocalDateTime lastAttemptAt) { this.lastAttemptAt = lastAttemptAt; return this; }
        public ProcessedEventsBuilder processedAt(LocalDateTime processedAt) { this.processedAt = processedAt; return this; }
        public ProcessedEvents build() {
            return new ProcessedEvents(id, eventId, eventType, eventVersion, schemaVersion, sourceService, aggregateType, aggregateId, aggregateVersion, eventPayload, status, attempts, lastError, topic, partitionId, offsetValue, firstReceivedAt, lastAttemptAt, processedAt);
        }
    }

}
