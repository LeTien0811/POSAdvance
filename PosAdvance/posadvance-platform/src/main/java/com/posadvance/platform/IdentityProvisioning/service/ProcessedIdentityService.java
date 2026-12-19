package com.posadvance.platform.IdentityProvisioning.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.posadvance.platform.IdentityProvisioning.dto.EventEnvelope;
import com.posadvance.platform.IdentityProvisioning.entity.ProcessedEvents;
import com.posadvance.platform.IdentityProvisioning.enums.EventStatus;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.IdentityProvisioning.repository.ProcessedEventsRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProcessedIdentityService {
    private static final Logger log = LoggerFactory.getLogger(ProcessedIdentityService.class);
    private final ProcessedEventsRepository processedEventsRepository;

    public boolean hasProcessedEvent(String eventId, List<String> eventStatus) {
        return processedEventsRepository.existsByEventIdAndStatusIn(eventId, eventStatus);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean createProcessedEvent(EventEnvelope envelope, String fullKafkaMessage, String topic, int partition,
            long offset) {
        try {
            var existEventOpt = processedEventsRepository.findByEventId(envelope.getEventId());

            if (existEventOpt.isPresent()) {
                ProcessedEvents exist = existEventOpt.get();
                if (EventStatus.PROCESSED.getStatus().equals(exist.getStatus())
                        || EventStatus.PROCESSING.getStatus().equals(exist.getStatus())
                        || EventStatus.PERMANENTLY_FAILED.getStatus().equals(exist.getStatus())) {
                    log.info("Event {} already exists with status {}. Skipping.", envelope.getEventId(),
                            exist.getStatus());
                    return false; // Đã xử lý hoặc đang chạy -> Bỏ qua
                }
                // Nếu là FAILED hoặc RECEIVED thì cho phép retry chạy tiếp
                return true;
            }

            if (envelope.getAggregateType() != null && envelope.getAggregateId() != null
                    && envelope.getAggregateVersion() != null) {
                boolean hasNewer = processedEventsRepository.existsNewerOrEqualProcessedVersion(
                        envelope.getAggregateType(),
                        envelope.getAggregateId(),
                        envelope.getAggregateVersion());
                if (hasNewer) {
                    log.warn(
                            "Stale event ignored: Event {} has aggregateVersion {} but a newer version was already processed for aggregateId {}.",
                            envelope.getEventId(), envelope.getAggregateVersion(), envelope.getAggregateId());
                    return false; // Event cũ đến muộn -> Bỏ qua, KHÔNG throw Exception
                }
            }

            ProcessedEvents newEvent = ProcessedEvents.builder()
                    // Không gán id thủ công: để Hibernate @GeneratedValue tự sinh UUID trên
                    // persist()
                    // Mapping thông tin Envelope
                    .eventId(envelope.getEventId())
                    .eventType(envelope.getEventType())
                    .eventVersion(envelope.getEventVersion())
                    .schemaVersion(envelope.getSchemaVersion())
                    .sourceService(envelope.getSourceService())
                    .aggregateType(envelope.getAggregateType())
                    .aggregateId(envelope.getAggregateId())
                    .aggregateVersion(envelope.getAggregateVersion())
                    // Metadata Kafka
                    .topic(topic)
                    .partitionId(partition)
                    .offsetValue(offset)
                    // Full chuỗi JSON Kafka
                    .eventPayload(fullKafkaMessage)
                    // Trạng thái khởi tạo
                    .status(EventStatus.RECEIVED.getStatus())
                    .attempts(1)
                    .firstReceivedAt(LocalDateTime.now())
                    .lastAttemptAt(LocalDateTime.now())
                    .build();

            processedEventsRepository.save(newEvent);
            return true;
        } catch (

        Exception e) {
            log.error("Error creating processed event", e);
            throw new BusinessException("Error creating processed event");
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void updateProcessedEvent(String eventId, EventStatus status, String errorMessage) {
        try {
            var eventOpt = processedEventsRepository.findByEventId(eventId);
            if (eventOpt.isEmpty()) {
                if (status == EventStatus.PERMANENTLY_FAILED) {
                    log.warn("Event {} not found when updating to PERMANENTLY_FAILED, creating fallback record.",
                            eventId);
                    ProcessedEvents fallbackEvent = ProcessedEvents.builder()
                            .eventId(eventId)
                            .eventType("UNKNOWN")
                            .eventPayload("N/A")
                            .status(EventStatus.PERMANENTLY_FAILED.getStatus())
                            .lastError(errorMessage)
                            .attempts(1)
                            .firstReceivedAt(LocalDateTime.now())
                            .lastAttemptAt(LocalDateTime.now())
                            .build();
                    processedEventsRepository.save(fallbackEvent);
                    return;
                }
                throw new RuntimeException("Event not found: " + eventId);
            }

            ProcessedEvents existingEvent = eventOpt.get();
            existingEvent.setStatus(status.getStatus());
            existingEvent.setLastError(errorMessage != null && !errorMessage.trim().isEmpty() ? errorMessage : null);
            existingEvent.setLastAttemptAt(LocalDateTime.now()); // Luôn cập nhật lần cuối có hành động

            if (status == EventStatus.PROCESSED) {
                existingEvent.setProcessedAt(LocalDateTime.now()); // Chỉ lưu nếu chạy thành công trọn vẹn
            }
            processedEventsRepository.save(existingEvent);

        } catch (Exception e) {
            log.error("Error updating processed event", e);
            throw new BusinessException("Error updating processed event");
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void eventStatusProcessing(String eventId) {
        ProcessedEvents existingEvent = processedEventsRepository.findByEventId(eventId)
                .orElseThrow(() -> new RuntimeException("Event not found"));
        if (EventStatus.FAILED.getStatus().equals(existingEvent.getStatus())) {
            existingEvent.setAttempts(existingEvent.getAttempts() + 1); // Tăng log retry
        }

        existingEvent.setStatus(EventStatus.PROCESSING.getStatus());
        existingEvent.setLastAttemptAt(LocalDateTime.now());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void eventStatusFailed(String eventId, String errMess) {
        updateProcessedEvent(eventId, EventStatus.FAILED, errMess);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void eventStatusPermanentlyFailed(String eventId, String errMess) {
        updateProcessedEvent(eventId, EventStatus.PERMANENTLY_FAILED, errMess);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void eventStatusProcessed(String eventId) {
        updateProcessedEvent(eventId, EventStatus.PROCESSED, null);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void saveUnparseableDltEvent(String rawPayload, String topic, int partition, long offset,
            String errorMessage) {
        try {
            ProcessedEvents newEvent = ProcessedEvents.builder()
                    // Không gán id thủ công
                    .eventId("UNPARSEABLE-" + topic + "-" + partition + "-" + offset)
                    .eventType("UNKNOWN") // Không biết loại gì vì không parse được
                    // Ghi nhận tọa độ
                    .topic(topic)
                    .partitionId(partition)
                    .offsetValue(offset)
                    // Lưu nguyên xi cái chuỗi lỗi đó vào payload
                    .eventPayload(rawPayload != null ? rawPayload : "NULL_PAYLOAD")
                    // Chốt sổ là hỏng vĩnh viễn
                    .status(EventStatus.PERMANENTLY_FAILED.getStatus())
                    .lastError(errorMessage)
                    .attempts(1)
                    .firstReceivedAt(LocalDateTime.now())
                    .lastAttemptAt(LocalDateTime.now())
                    .build();

            processedEventsRepository.save(newEvent);
        } catch (Exception e) {
            // Lỗi cấp độ thấp nhất, chỉ có thể log ra console
            log.error("CRITICAL ERROR: Không thể lưu Unparseable DLT Event vào Database", e);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void eventStatusBlockedConfiguration(String id) {
        updateProcessedEvent(id, EventStatus.BLOCKED_CONFIGURATION, "STORE_STAFF_REALM_ROLE_NOT_CONFIGURED");
    }

    // Constructor tường minh thay @RequiredArgsConstructor của Lombok.
    public ProcessedIdentityService(ProcessedEventsRepository processedEventsRepository) {
        this.processedEventsRepository = processedEventsRepository;
    }

}
