package com.posadvance.platform.authorization.internal.entity;

import java.time.LocalDateTime;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "merchant_roles_assignment", schema = "authorization_schema", uniqueConstraints = {
        @UniqueConstraint(columnNames = { "merchant_id", "role_id" })
}, indexes = {
        @Index(name = "idx_roles_merchant_status", columnList = "merchant_id, status")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MerchantRolesAssignment {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "merchant_role_id", nullable = false)
    @EqualsAndHashCode.Include
    private String merchantRoleId;

    @Column(name ="merchant_id", nullable = false)
    private String merchantId;

    @Column(name="role_id", nullable = false)
    private String roleId;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "created_by")
    private String createdBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
