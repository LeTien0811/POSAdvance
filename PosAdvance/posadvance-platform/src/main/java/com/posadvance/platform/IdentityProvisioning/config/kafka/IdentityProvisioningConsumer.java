package com.posadvance.platform.IdentityProvisioning.config.kafka;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.IdentityProvisioning.dto.EventEnvelope;
import com.posadvance.platform.IdentityProvisioning.dto.RoleAssignmentRequested;
import com.posadvance.platform.IdentityProvisioning.exception.InvalidKafkaEventException;
import com.posadvance.platform.IdentityProvisioning.service.IdentityProvisioningService;
import com.posadvance.platform.IdentityProvisioning.service.ProcessedIdentityService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class IdentityProvisioningConsumer {
    private static final Logger log = LoggerFactory.getLogger(IdentityProvisioningConsumer.class);
    private final ObjectMapper objectMapper;
    private final IdentityProvisioningService provisioningService;
    private final com.posadvance.platform.IdentityProvisioning.service.NativeStoreIdentityProvisioning nativeProvisioning;
    private final ProcessedIdentityService processedIdentityService;

    @KafkaListener(topics = "identity.role-assignment.requested.v1", groupId = "${identity.kafka.consumer-group:identity-provisioning}", autoStartup = "#{${spring.kafka.listener.auto-startup:false} && ${identity.legacy-role-assignment.enabled:false}}")
    public void consume(String kafkaMessage, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            @Header(KafkaHeaders.OFFSET) long offset) {
        try {
            EventEnvelope envelope = objectMapper.readValue(kafkaMessage, EventEnvelope.class);

            boolean shouldProcess = processedIdentityService.createProcessedEvent(envelope, kafkaMessage, topic,
                    partition, offset);

            if (!shouldProcess) {
                return;
            }

            RoleAssignmentRequested businessEvent = objectMapper.readValue(envelope.getPayload(),
                    RoleAssignmentRequested.class);

            provisioningService.processRoleAssignmentRequested(envelope, businessEvent);
        } catch (JsonProcessingException e) {

            log.error(
                    "Invalid Kafka event payload",
                    e);

            throw new InvalidKafkaEventException(
                    "Invalid Kafka event payload",
                    e);
        }
    }

    @KafkaListener(topics = "identity.role-assignment.requested.v1.dlt", groupId = "${identity.kafka.consumer-group:identity-provisioning}", autoStartup = "#{${spring.kafka.listener.auto-startup:false} && ${identity.legacy-role-assignment.enabled:false}}")
    public void consumeDlt(String payload,
            @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            @Header(KafkaHeaders.OFFSET) long offset) {
        try {
            EventEnvelope event = objectMapper.readValue(payload, EventEnvelope.class);
            // Ghi nhận hết cứu vào DB
            processedIdentityService.eventStatusPermanentlyFailed(event.getEventId(),
                    "Max retries reached. Moved to DLT.");
            log.error("Event {} permanently failed and moved to DLT", event.getEventId());
        } catch (JsonProcessingException e) {
            // TH2: Thông điệp bị hỏng hoàn toàn, không thể parse ra Envelope
            log.error("DLT Message is totally corrupted. Topic: {}, Partition: {}, Offset: {}", topic, partition,
                    offset);

            // Ghi RAW DLT LOG xuống Database để Audit
            processedIdentityService.saveUnparseableDltEvent(
                    payload,
                    topic,
                    partition,
                    offset,
                    "Corrupted JSON Payload: " + e.getMessage());
        } catch (Exception e) {
            log.error("Error processing DLT message", e);
        }

    }

    @KafkaListener(topics = "identity.store-role-assignment.requested.v1", groupId = "${identity.kafka.consumer-group:identity-provisioning}", autoStartup = "#{${spring.kafka.listener.auto-startup:false} && ${identity.native-store.enabled:false}}")
    public void consumeNative(String message, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition, @Header(KafkaHeaders.OFFSET) long offset)
            throws JsonProcessingException {
        var envelope = objectMapper.readValue(message, EventEnvelope.class);
        if (!processedIdentityService.createProcessedEvent(envelope, message, topic, partition, offset))
            return;
        nativeProvisioning.process(envelope, objectMapper.readValue(envelope.getPayload(),
                com.posadvance.platform.IdentityProvisioning.dto.NativeStoreRoleAssignment.class));
    }

    @KafkaListener(topics = "identity.store-desired-state.v1", groupId = "${identity.kafka.consumer-group:identity-provisioning}", autoStartup = "#{${spring.kafka.listener.auto-startup:false} && ${identity.native-store.enabled:false}}")
    public void consumeNativeDesired(String message, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition, @Header(KafkaHeaders.OFFSET) long offset)
            throws JsonProcessingException {
        var envelope = objectMapper.readValue(message, EventEnvelope.class);
        if (!processedIdentityService.createProcessedEvent(envelope, message, topic, partition, offset))
            return;
        nativeProvisioning.processDesired(envelope, objectMapper.readValue(envelope.getPayload(),
                com.posadvance.platform.IdentityProvisioning.dto.NativeIdentitySourceContracts.DesiredEvent.class));
    }

    // Constructor tường minh thay @RequiredArgsConstructor của Lombok.
    public IdentityProvisioningConsumer(ObjectMapper objectMapper, IdentityProvisioningService provisioningService, com.posadvance.platform.IdentityProvisioning.service.NativeStoreIdentityProvisioning nativeProvisioning, ProcessedIdentityService processedIdentityService) {
        this.objectMapper = objectMapper;
        this.provisioningService = provisioningService;
        this.nativeProvisioning = nativeProvisioning;
        this.processedIdentityService = processedIdentityService;
    }

}
