package com.posadvance.platform.merchant.internal.service.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.dto.CreateOutboxEventCommand;
import com.posadvance.platform.merchant.api.dto.MerchantEventsOutboxStatus;
import com.posadvance.platform.merchant.internal.entity.MerchantOutboxEvent;
import com.posadvance.platform.merchant.internal.repository.MerchantOutboxEventsRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class MerchantOutboxEventsService implements com.posadvance.platform.merchant.api.merchant.MerchantOutboxApi {
    @Transactional
    public void append(CreateOutboxEventCommand command) {
        createOutboxEvent(command);
    }

    
    public java.util.Optional<String> findPayload(String eventId) {
        return outboxEventsRepository.findByEventId(eventId).map(MerchantOutboxEvent::getPayload);
    }

    
    @Transactional
    public void markPublished(String eventId) {
        outboxEventsRepository.findByEventId(eventId).ifPresent(event -> {
            event.setStatus("PUBLISHED");
            event.setPublishedAt(java.time.LocalDateTime.now());
            outboxEventsRepository.save(event);
        });
    }

    private final ObjectMapper objectMapper;
    private final MerchantOutboxEventsRepository outboxEventsRepository;

    @Transactional
    public MerchantOutboxEvent createOutboxEvent(CreateOutboxEventCommand command) {
        if (command.aggregateId() == null || command.aggregateId().isBlank()) {
            throw new IllegalArgumentException("aggregateId is required");
        }
        if (command.eventKey() == null || command.eventKey().isBlank()) {
            throw new IllegalArgumentException("eventKey is required");
        }
        if (command.payload() == null) {
            throw new IllegalArgumentException("payload is required");
        }
        if (command.eventId() == null || command.eventId().isBlank()) {
            throw new IllegalArgumentException("eventId is required");
        }

        try {
            MerchantOutboxEvent event = MerchantOutboxEvent.builder()
                    .eventId(command.eventId())
                    .sourceService(command.sourceService())
                    .aggregateType(command.aggregateType())
                    .aggregateId(command.aggregateId())
                    .eventType(command.eventType())
                    .eventVersion(command.eventVersion())
                    .schemaVersion(command.schemaVersion())
                    .aggregateVersion(command.aggregateVersion())
                    .topic(command.topic())
                    .eventKey(command.eventKey())
                    .occurredAt(command.occurredAt())
                    .traceId(command.traceId())
                    .payload(objectMapper.writeValueAsString(command.payload()))
                    .status(MerchantEventsOutboxStatus.PENDING.getStatus())
                    .attempts(0)
                    .build();
            return outboxEventsRepository.save(event);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize outbox event to JSON", e);
            throw new BusinessException("Hệ thống đang bận vui lòng thử lại sau", HttpStatus.SERVICE_UNAVAILABLE);
        }
    }
}
