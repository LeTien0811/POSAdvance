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
import jakarta.persistence.Version;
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

    // Cột delegable legacy (V5_77): KHÔNG còn là căn cứ cấp/ủy quyền lại
    // từ REVIEW-05. Quyết định grant/redelegate chỉ theo grantClassification
    // bên dưới; delegable true/false đều không mở quyền khi chưa phân loại.
    // Giữ cột cho tương thích dữ liệu, xem RbacPolicy.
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

    // Khóa lạc quan đồng đều với BusinessRoles: sửa/đổi trạng thái phải
    // gửi expectedVersion khớp, lệch trả 409 thay vì ghi đè âm thầm.
    @Version
    @Column(name = "version", nullable = false, columnDefinition = "bigint default 0")
    @Builder.Default
    private Long version = 0L;
}
