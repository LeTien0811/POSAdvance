package com.posadvance.platform.authorization.internal.producer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.authorization.api.dto.decision.DecisionLogEvent;
import com.posadvance.platform.authorization.internal.entity.AuthorizationDecisions;
import com.posadvance.platform.authorization.internal.repository.authorizationDecisions.AuthorizationDecisionsRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@RequiredArgsConstructor
@Slf4j
public class AuthorizationDecisionAuditProducer {

    public static final String TOPIC_DECISION_LOG = "authorization.decision-log.v1";

    private final Optional<KafkaTemplate<String, String>> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final AuthorizationDecisionsRepository authorizationDecisionsRepository;

    @Async
    public void sendDecisionLog(DecisionLogEvent event) {
        boolean published = false;

        if (kafkaTemplate.isPresent()) {
            try {
                String payload = objectMapper.writeValueAsString(event);
                kafkaTemplate.get().send(TOPIC_DECISION_LOG, event.getDecisionId(), payload)
                        .whenComplete((result, ex) -> {
                            if (ex == null) {
                                log.info("Kafka Producer sent decision audit event successfully. DecisionId: [{}], Action: [{}], Decision: [{}]",
                                        event.getDecisionId(), event.getActionCode(), event.getDecision());
                            } else {
                                log.error("Kafka Producer failed to send decision audit event [{}]: {}. Fallback to DB.",
                                        event.getDecisionId(), ex.getMessage());
                                fallbackSaveToDatabase(event);
                            }
                        });
                published = true;
            } catch (Exception e) {
                log.warn("Kafka Producer serialization error for [{}]: {}. Fallback to direct DB save.",
                        event.getDecisionId(), e.getMessage());
            }
        }

        if (!published) {
            fallbackSaveToDatabase(event);
        }
    }

    private void fallbackSaveToDatabase(DecisionLogEvent event) {
        try {
            AuthorizationDecisions entity = AuthorizationDecisions.builder()
                    .decisionId(event.getDecisionId())
                    .requestId(event.getRequestId())
                    .traceId(event.getTraceId())
                    .callerService(event.getCallerService())
                    .keycloakUserId(event.getKeycloakUserId())
                    .membershipId(event.getMembershipId())
                    .merchantId(event.getMerchantId())
                    .actionCode(event.getActionCode())
                    .resourceType(event.getResourceType())
                    .resourceId(event.getResourceId())
                    .storeId(event.getStoreId())
                    .contextData(event.getContextData())
                    .decision(event.getDecision())
                    .reasonCode(event.getReasonCode())
                    .authorizationVersion(event.getAuthorizationVersion())
                    .latencyMs(event.getLatencyMs())
                    .createdAt(event.getCreatedAt())
                    .build();

            authorizationDecisionsRepository.save(entity);
            log.info("Saved decision audit log directly to DB via async fallback: [{}]", event.getDecisionId());
        } catch (Exception ex) {
            log.error("Failed to save decision audit log directly to DB: {}", ex.getMessage(), ex);
        }
    }
}
