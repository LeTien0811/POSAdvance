package com.posadvance.platform.membership.internal.repository.invitation;

import com.posadvance.platform.membership.internal.entity.StaffInvitation;
import com.posadvance.platform.membership.internal.enums.InvitationStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StaffInvitationRepository extends JpaRepository<StaffInvitation, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select invitation from StaffInvitation invitation where invitation.invitationId = :id")
    Optional<StaffInvitation> lockById(@Param("id") String id);

    Optional<StaffInvitation> findByMerchantIdAndEmailIgnoreCaseAndStatus(
            String merchantId, String email, InvitationStatus status);

    boolean existsByMerchantIdAndEmailIgnoreCaseAndStatusAndExpiresAtAfterAndInvitationIdNot(
            String merchantId, String email, InvitationStatus status, Instant now, String invitationId);

    List<StaffInvitation> findTop2ByEmailIgnoreCaseAndStatusAndExpiresAtAfter(
            String email, InvitationStatus status, Instant now);

    Page<StaffInvitation> findByMerchantId(String merchantId, Pageable pageable);

    Page<StaffInvitation> findByMerchantIdIn(java.util.Collection<String> merchantIds, Pageable pageable);

    @Query("select invitation.invitationId from StaffInvitation invitation where invitation.status = :status and invitation.expiresAt <= :now order by invitation.expiresAt, invitation.invitationId")
    List<String> findDueExpiryIds(@Param("status") InvitationStatus status, @Param("now") Instant now, Pageable pageable);
}
