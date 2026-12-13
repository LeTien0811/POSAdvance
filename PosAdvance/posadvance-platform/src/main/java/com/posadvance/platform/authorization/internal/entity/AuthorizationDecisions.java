package com.posadvance.platform.authorization.internal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.springframework.data.domain.Persistable;

import java.time.LocalDateTime;

@Entity
@Table(name = "authorization_decisions", schema = "authorization_schema", indexes = {
        @Index(name = "idx_auth_decisions_membership_created", columnList = "membership_id, created_at"),
        @Index(name = "idx_auth_decisions_merchant_created", columnList = "merchant_id, created_at"),
        @Index(name = "idx_auth_decisions_decision_created", columnList = "decision, created_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuthorizationDecisions implements Persistable<String> {

    @Id
    @Column(name = "decision_id", nullable = false)
    private String decisionId;

    @Transient
    @Builder.Default
    private boolean isNewEntity = true;

    @Override
    public String getId() {
        return this.decisionId;
    }

    @Override
    public boolean isNew() {
        return isNewEntity;
    }

    @Column(name = "request_id")
    private String requestId;

    @Column(name = "trace_id")
    private String traceId;

    @Column(name = "caller_service", nullable = false)
    private String callerService;

    @Column(name = "keycloak_user_id", nullable = false)
    private String keycloakUserId;

    @Column(name = "membership_id", nullable = false)
    private String membershipId;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "action_code", nullable = false)
    private String actionCode;

    @Column(name = "resource_type")
    private String resourceType;

    @Column(name = "resource_id")
    private String resourceId;

    @Column(name = "membership_scope")
    private String membershipScope;

    @Column(name = "store_id", nullable = false)
    private String storeId;

    @Column(name = "context_data", nullable = false, columnDefinition = "TEXT")
    private String contextData;

    @Column(name = "decision", nullable = false)
    private String decision;

    @Column(name = "reason_code", nullable = false)
    private String reasonCode;

    @Column(name = "authorization_version")
    private Integer authorizationVersion;

    @Column(name = "latency_ms")
    private Long latencyMs;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
