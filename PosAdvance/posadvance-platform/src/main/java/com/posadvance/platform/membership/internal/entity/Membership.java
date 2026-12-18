package com.posadvance.platform.membership.internal.entity;

import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.posadvance.platform.membership.api.dto.MembershipDto;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.Accessors;

@Entity
@Table(schema = "membership_schema", name = "membership",
        uniqueConstraints = @UniqueConstraint(columnNames = {"subject"}))
@Getter
@Setter 
@Accessors(fluent = true)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class Membership {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "membership_id", nullable = false)
    private String membershipId;

    //Keycloak User ID
    @Column(name = "subject", nullable = false)
    private String subject;

    @Column(name = "first_name", columnDefinition = "text")
    private String firstName;

    @Column(name = "last_name", columnDefinition = "text")
    private String lastName;
    
    @Column(name = "full_name", columnDefinition = "text")
    private String fullName;

    @Column(name = "email", columnDefinition = "text")
    private String email;

    @Column(name = "phone", columnDefinition = "text")
    private String phone;

    // Mốc đồng bộ tên gần nhất từ Keycloak (MB-02 ghi khi SYNCED); NULL = chưa từng đồng bộ.
    @Column(name = "name_synced_at")
    private Instant nameSyncedAt;

    @Column(name = "status", nullable = false, length = 30)
    private String status;

    @Column(name = "status_reason", length = 64)
    private String statusReason;

    // Mốc hết hạn đình chỉ; chỉ có giá trị khi status = SUSPENDED.
    @Column(name = "suspended_until")
    private Instant suspendedUntil;

    // ADMIN_LOCK = khóa bởi admin (INACTIVE), LIFECYCLE = INACTIVE vòng đời
    // thường, NULL khi ACTIVE/SUSPENDED. Chặn tự kích hoạt lại ADMIN_LOCK.
    @Column(name = "status_origin", length = 30)
    private String statusOrigin;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    public MembershipDto facts() {
        return new MembershipDto(membershipId, status, createdAt, version);
    }
}
