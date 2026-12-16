package com.posadvance.platform.authorization.internal.entity;

import com.posadvance.platform.authorization.internal.enums.RoleStatus;
import com.posadvance.platform.authorization.api.permission.PermissionScope;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "permissions", schema = "authorization_schema", uniqueConstraints = {
        @UniqueConstraint(columnNames = { "code" })
})
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class Permissions {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "permission_id", nullable = false)
    @EqualsAndHashCode.Include
    private String permissionId;

    @Column(name = "code", nullable = false, unique = true)
    private String code;

    @Column(name = "service_code", nullable = false)
    private String serviceCode;

    
    @Column(name = "resource", nullable = false)
    private String resource;

    @Column(name = "action", nullable = false)
    private String action;

    // Dữ liệu cũ cần được phân loại trước khi permission được dùng để cấp quyền.
    @Enumerated(EnumType.STRING)
    @Column(name = "permission_scope", length = 20)
    private PermissionScope permissionScope;

    // Phân loại ủy quyền tường minh (cột delegable, V5_77): scope KHÔNG tương
    // đương delegable. null/false = chưa phân loại hoặc không được ủy quyền
    // lại (fail-closed); chỉ true mới xuất hiện trong catalog chọn quyền và
    // được redelegate. Quyền nhạy cảm delegable=false vẫn cấp được qua đường
    // protected grant của Owner (DEC-AUTH-03/07), xem RbacPolicy.
    @Column(name = "delegable")
    private Boolean delegable;

    // Phân loại cấp quyền tường minh (V5_82): REDELEGABLE / PROTECTED /
    // SERVICE_ONLY / SYSTEM_ONLY; null = chưa phân loại (unknown),
    // fail-closed cho grant mới. delegable=false không còn phải gánh cả
    // nghĩa protected lẫn chưa phân loại. Xem RbacPolicy.
    @Column(name = "grant_classification", length = 20)
    private String grantClassification;

    @Column(name = "description", nullable = false, columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    @Builder.Default
    private RoleStatus status = RoleStatus.ACTIVE;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
