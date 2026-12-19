package com.posadvance.platform.authorization.internal.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.Instant;

@Entity
@Table(name = "role_change_audit", schema = "authorization_schema")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RoleChangeAudit {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String auditId;

    // Audit ở WorkingContext GROUP không có Merchant đích: merchantId null,
    // groupId là phạm vi tổ chức của bản ghi (V5_134). Audit Merchant/Store
    // vẫn ghi merchantId như cũ; DB chặn cả hai cùng null.
    @Column(nullable = true)
    private String merchantId;

    private String groupId;

    private String actorMembershipId;

    private String actorIdentityId;

    private String actorKind;

    private String targetMembershipId;

    private String roleId;

    private String permissionId;

    private String action;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String beforeState;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String afterState;

    private String reason;

    private String correlationId;

    private Instant createdAt;
}
