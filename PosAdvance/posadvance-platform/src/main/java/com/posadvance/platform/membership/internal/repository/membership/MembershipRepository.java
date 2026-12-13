package com.posadvance.platform.membership.internal.repository.membership;

import com.posadvance.platform.membership.internal.entity.Membership;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

import java.util.Optional;

public interface MembershipRepository extends JpaRepository<Membership, String>,
        JpaSpecificationExecutor<Membership> {

    Optional<Membership> findByMembershipId(String membershipId);

    Optional<Membership> findBySubject(String subject);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Membership> findLockedBySubject(String subject);
}
