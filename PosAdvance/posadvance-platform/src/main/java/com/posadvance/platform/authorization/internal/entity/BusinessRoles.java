package com.posadvance.platform.authorization.internal.entity;


import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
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
@Table(name = "business_roles", schema = "authorization_schema", uniqueConstraints = {
                @UniqueConstraint(columnNames = { "code" })
}, indexes = {
                @Index(name = "idx_business_roles_status", columnList = "status")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class BusinessRoles {

        @Id
        @GeneratedValue(strategy = GenerationType.UUID)
        @Column(name = "role_id", nullable = false)
        @EqualsAndHashCode.Include
        private String roleId;

        @Column(name = "code", nullable = false)
        private String code;

        @Column(name = "name", nullable = false)
        private String name;

        @Column(name = "description", nullable = false, columnDefinition = "TEXT")
        private String description;

        @Column(name = "created_by_domain")
        private String createdByDomain;

        @Column(name = "role_scope")
        private String roleScope;

        @Column(name = "source_role_id", updatable = false)
        private String sourceRoleId;

        @Column(name = "owner_scope", length = 16)
        private String ownerScope;

        @Column(name = "owner_id")
        private String ownerId;

        @Column(name = "created_scope", length = 16, updatable = false)
        private String createdScope;

        @Column(name = "created_space_id", updatable = false)
        private String createdSpaceId;

        @Column(name = "created_by_member", updatable = false)
        private String createdByMember;

        @Column(name = "initial_role", nullable = false, columnDefinition = "boolean default false")
        private boolean initialRole;

        @Column(name = "status", nullable = false)
        private String status;

        @Version
        @Column(name = "version", nullable = false, columnDefinition = "bigint default 0")
        private Long version;

        @CreationTimestamp
        @Column(name = "created_at", nullable = false, updatable = false)
        private LocalDateTime createdAt;

        @UpdateTimestamp
        @Column(name = "updated_at")
        private LocalDateTime updatedAt;
}
