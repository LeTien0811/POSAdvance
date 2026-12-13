package com.posadvance.platform.merchant.internal.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.merchant.api.dto.MerchantEventsOutboxStatus;
import com.posadvance.platform.merchant.internal.dto.EventEnvelope;
import com.posadvance.platform.merchant.internal.entity.MerchantOutboxEvent;
import com.posadvance.platform.merchant.internal.repository.MerchantOutboxEventsRepository;
import com.posadvance.platform.merchant.internal.service.event.MerchantOutboxEventStatusService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
@EnableScheduling
@Slf4j
@ConditionalOnProperty(name = "outbox.publisher.enabled", havingValue = "true", matchIfMissing = true)
public class MerchantOutboxPublisher {

    private final MerchantOutboxEventsRepository outboxEventsRepository;
    private final Optional<KafkaTemplate<String, String>> kafkaTemplate;
    private final MerchantOutboxEventStatusService eventStatusService;
    private final ObjectMapper objectMapper;

    @Scheduled(fixedDelayString = "${outbox.publisher.delay-ms:1000}")
    public void publish() {
        if (kafkaTemplate.isEmpty()) {
            return;
        }

        List<MerchantOutboxEvent> merchantOutboxEvents = outboxEventsRepository
                .findTop100ByStatusOrderByCreatedAtAsc(MerchantEventsOutboxStatus.PENDING.getStatus());

        for (MerchantOutboxEvent outboxEvent : merchantOutboxEvents) {
            publish(outboxEvent);
        }
    }

    public void publish(MerchantOutboxEvent outboxEvent) {
        if (kafkaTemplate.isEmpty()) {
            log.debug("KafkaTemplate not configured. Skipping outbox publish for event [{}]", outboxEvent.getEventId());
            return;
        }

        try {
            EventEnvelope envelope = new EventEnvelope(
                    outboxEvent.getEventId(),
                    outboxEvent.getEventType(),
                    outboxEvent.getEventVersion(),
                    outboxEvent.getSchemaVersion(),
                    outboxEvent.getSourceService(),
                    outboxEvent.getAggregateType(),
                    outboxEvent.getAggregateId(),
                    outboxEvent.getAggregateVersion(),
                    outboxEvent.getOccurredAt(),
                    outboxEvent.getTraceId(),
                    outboxEvent.getPayload());

            String json = objectMapper.writeValueAsString(envelope);

            kafkaTemplate.get().send(outboxEvent.getTopic(), outboxEvent.getEventKey(), json)
                    .get(5, TimeUnit.SECONDS);

            eventStatusService.markPublished(outboxEvent.getMerchantOutboxEventId());
            log.info("Outbox event [{}] published successfully to topic [{}]", outboxEvent.getEventId(),
                    outboxEvent.getTopic());

        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("Failed to publish outbox event [{}]: {}", outboxEvent.getEventId(), e.getMessage());
            eventStatusService.markFailedAttempt(outboxEvent.getMerchantOutboxEventId(), e.getMessage());
        }
    }
}
