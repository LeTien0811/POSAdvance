package com.posadvance.platform.IdentityProvisioning.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

import org.springframework.stereotype.Service;

import com.posadvance.platform.IdentityProvisioning.dto.EventEnvelope;
import com.posadvance.platform.IdentityProvisioning.dto.RoleAssignmentRequested;
import com.posadvance.platform.IdentityProvisioning.enums.EventStatus;
import com.posadvance.platform.IdentityProvisioning.enums.ProvisionableIdentityRole;
import com.posadvance.platform.common.exception.BusinessException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
@RequiredArgsConstructor
public class IdentityProvisioningService {
    private static final Logger log = LoggerFactory.getLogger(IdentityProvisioningService.class);
    private final KeycloakIdentityClientService keycloakIdentityClientService;
    private final ProcessedIdentityService processedIdentityService;

    public void processRoleAssignmentRequested(EventEnvelope envelope, RoleAssignmentRequested event) {
        ProvisionableIdentityRole role;

        try {
            if (envelope.getEventId() == null || envelope.getEventId().trim().isEmpty() ||
                    !"IDENTITY_ROLE_ASSIGNMENT_REQUESTED".equals(envelope.getEventType()) ||
                    envelope.getSchemaVersion() == null || envelope.getSchemaVersion() != 1 ||
                    envelope.getEventVersion() == null || envelope.getEventVersion() != 1 ||
                    !"MERCHANT_SERVICE".equals(envelope.getSourceService()) ||
                    !"MERCHANT_MEMBERSHIP".equals(envelope.getAggregateType()) ||
                    envelope.getAggregateId() == null || envelope.getAggregateId().trim().isEmpty() ||
                    envelope.getPayload() == null || envelope.getPayload().trim().isEmpty()) {
                log.error("Invalid Event Envelope Contract. Event ID: {}", envelope.getEventId());

                // Nếu EventId null thì không ghi xuống DB được, throw Exception cho Kafka xử lý
                // quăng vào DLT
                if (envelope.getEventId() == null || envelope.getEventId().trim().isEmpty()) {
                    throw new BusinessException("Envelope EventId is null");
                }
                processedIdentityService.eventStatusPermanentlyFailed(envelope.getEventId(),
                        "Invalid Event Envelope Contract Metadata");
                return;
            }

            if (processedIdentityService.hasProcessedEvent(envelope.getEventId(),
                    List.of(EventStatus.PROCESSED.getStatus()))) {
                log.info("Event {} already processed. Skipping.", envelope.getEventId());
                return;
            }

            processedIdentityService.eventStatusProcessing(envelope.getEventId());

            if (event.getData() == null || event.getData().getKeycloakUserId() == null
                    || event.getData().getRole() == null
                    || event.getData().getKeycloakUserId().isBlank() || event.getData().getRole().isBlank()) {

                log.error("Invalid role assignment request. Event: {}", event.getEventId());
                // Cập nhật thành lỗi vĩnh viễn
                processedIdentityService.eventStatusPermanentlyFailed(event.getEventId(),
                        "Invalid role assignment request (Empty fields)");
                // Return luôn chứ không ném Exception, để Kafka coi như message này đã xử lý
                // xong (dù là xử lý rác) và không retry nữa.
                return;
            }

            if (!java.util.Set.of("MERCHANT_OWNER", "MERCHANT_STAFF").contains(event.getData().getRole())) {
                throw new IllegalArgumentException("MERCHANT_ROLE_CONTRACT_REQUIRED");
            }
            role = ProvisionableIdentityRole
                    .valueOf(
                            event.getData()
                                    .getRole());

            if (!keycloakIdentityClientService.hasRole(String.valueOf(event.getData().getKeycloakUserId()),
                    role.name())) {

                keycloakIdentityClientService.assignRole(String.valueOf(event.getData().getKeycloakUserId()),
                        role.name());
            } else {
                log.info("User {} already has role {}. Skipping.", event.getData().getKeycloakUserId(),
                        role.name());
                processedIdentityService.eventStatusProcessed(event.getEventId());
                return;
            }

            processedIdentityService.eventStatusProcessed(event.getEventId());

            log.info("Processing events Success: {}", event);
            return;
        } catch (IllegalArgumentException e) {
            processedIdentityService.eventStatusPermanentlyFailed(envelope.getEventId(),
                    "Role is not provisionable: " + event.getData().getRole());

            throw new BusinessException(
                    "Role is not provisionable");

        } catch (Exception e) {
            log.error("Error processing role assignment request", e);
            if (envelope != null && envelope.getEventId() != null) {
                processedIdentityService.eventStatusFailed(envelope.getEventId(), e.getMessage());
            }

            throw new BusinessException("Error processing role assignment request");
        }
    }

    // Constructor tường minh thay @RequiredArgsConstructor của Lombok.
    public IdentityProvisioningService(KeycloakIdentityClientService keycloakIdentityClientService, ProcessedIdentityService processedIdentityService) {
        this.keycloakIdentityClientService = keycloakIdentityClientService;
        this.processedIdentityService = processedIdentityService;
    }

}
