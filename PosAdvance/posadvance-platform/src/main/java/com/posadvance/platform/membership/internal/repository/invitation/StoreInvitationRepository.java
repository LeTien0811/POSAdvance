package com.posadvance.platform.membership.internal.repository.invitation;

import com.posadvance.platform.membership.internal.entity.StoreInvitation;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StoreInvitationRepository extends JpaRepository<StoreInvitation, String> {
    Page<StoreInvitation> findByStoreId(String storeId, Pageable pageable);
    boolean existsByStoreIdAndEmailIgnoreCaseAndStatusAndExpiresAtAfter(String storeId, String email,
            String status, Instant now);
    boolean existsByStoreIdAndEmailIgnoreCaseAndStatusAndExpiresAtAfterAndInvitationIdNot(String storeId, String email,
            String status, Instant now, String invitationId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select invitation from StoreInvitation invitation where invitation.invitationId = :id")
    Optional<StoreInvitation> lockById(@Param("id") String id);

    @Query("select invitation.invitationId from StoreInvitation invitation where invitation.status = :status and invitation.expiresAt <= :now order by invitation.expiresAt, invitation.invitationId")
    List<String> findDueExpiryIds(@Param("status") String status, @Param("now") Instant now, Pageable pageable);
}
