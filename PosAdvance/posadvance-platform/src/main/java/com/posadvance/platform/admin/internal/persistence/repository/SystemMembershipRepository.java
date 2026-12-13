package com.posadvance.platform.admin.internal.persistence.repository;

import com.posadvance.platform.admin.internal.persistence.entity.SystemMembershipEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface SystemMembershipRepository extends JpaRepository<SystemMembershipEntity, UUID> {
    Optional<SystemMembershipEntity> findByKeycloakUserId(String keycloakUserId);

    long countByMembershipTypeAndStatus(String membershipType, String status);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select member from SystemMembershipEntity member where member.id = :id")
    Optional<SystemMembershipEntity> lockForGroupAuthority(@org.springframework.data.repository.query.Param("id") UUID id);
}
