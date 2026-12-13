package com.posadvance.platform.authorization.internal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import java.time.LocalDateTime;

@Entity
@Table(name = "role_permissions_assignment", schema = "authorization_schema", uniqueConstraints = {
                @UniqueConstraint(columnNames = { "role_id", "permission_id" })
}, indexes = {
                @Index(name = "idx_role_permissions_role_id", columnList = "role_id"),
                @Index(name = "idx_role_permissions_permission_id", columnList = "permission_id"),
                })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RolePermissionsAssignment {
        @Id
        @GeneratedValue(strategy = GenerationType.UUID)
        @Column(name = "role_permission_id", nullable = false)
        private String rolePermissionId;

        @Column(name = "role_id", nullable = false)
        private String roleId;

        @Column(name = "permission_id", nullable = false)
        private String permissionId;

        @CreationTimestamp
        @Column(name = "created_at", nullable = false, updatable = false)
        private LocalDateTime createdAt;

        @Column(name = "created_by", nullable = true)
        private String createdBy;

        @Column(name = "active", nullable = false)
        @Builder.Default
        private boolean active = true;

        @ManyToOne
        @JoinColumn(name = "role_id", referencedColumnName = "role_id", insertable = false, updatable = false, foreignKey = @ForeignKey(name = "fk_role_permissions_role"))
        private BusinessRoles businessRole;

        @ManyToOne
        @JoinColumn(name = "permission_id", referencedColumnName = "permission_id", insertable = false, updatable = false, foreignKey = @ForeignKey(name = "fk_role_permissions_permission"))
        private Permissions permission;
}
