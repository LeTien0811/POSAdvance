package com.posadvance.platform.membership.internal.service.invitation;

import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.InvitationIdentityProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.api.invitation.InvitationTokens;
import com.posadvance.platform.membership.internal.dto.invitation.StaffInvitationResponse;
import com.posadvance.platform.membership.internal.entity.StaffInvitation;
import com.posadvance.platform.membership.internal.entity.StoreInvitation;
import com.posadvance.platform.membership.internal.repository.invitation.StaffInvitationRepository;
import com.posadvance.platform.membership.internal.repository.invitation.StoreInvitationRepository;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InvitationReadService {
    private final StaffInvitationRepository staffInvitations;
    private final StoreInvitationRepository storeInvitations;
    private final InvitationIdentityProvider identities;
    private final InvitationTokens tokens;
    private final CurrentActorContextProvider actors;
    private final MerchantQueryApi merchants;
    private final WorkspaceAccessApi workspaces;
    private final MerchantStoreAssignmentApi bindings;
    private final InvitationRecipientEligibilityPolicy eligibility;

    public record StoreInvitationResponse(String id, String storeId, String merchantId, String status,
            Instant expiresAt, String acceptedMembershipId, Long version, boolean responseSupported,
            boolean declineSupported, LocalDate workingStart, LocalDate workingEnd, String timeZoneId,
            String phone) {
    }

    private BusinessException invalidInvitation() {
        return new BusinessException("INVITATION_INVALID", HttpStatus.FORBIDDEN);
    }

    private void requireRecipient(String invitationEmail, String token, String expectedHash) {
        var identity = identities.currentVerified();
        if (invitationEmail == null || !identity.email().equalsIgnoreCase(invitationEmail.trim())
                || !tokens.matches(token, expectedHash)) {
            throw invalidInvitation();
        }
    }

    private void requireUnexpired(Instant expiresAt) {
        if (expiresAt == null || !expiresAt.isAfter(Instant.now())) {
            throw new BusinessException("INVITATION_EXPIRED", HttpStatus.GONE);
        }
    }

    StaffInvitationResponse staffResponse(StaffInvitation invitation, String merchantName) {
        return staffResponse(invitation, merchantName, true);
    }

    StaffInvitationResponse staffResponse(StaffInvitation invitation, String merchantName, boolean responseSupported) {
        Map<String, Long> roles = invitation.getRoleVersions() == null ? Map.of() : invitation.getRoleVersions();
        List<String> stores = invitation.getStoreIds() == null ? List.of() : invitation.getStoreIds();
        return new StaffInvitationResponse(invitation.getInvitationId(), invitation.getMerchantId(), merchantName,
                invitation.getEmail(), invitation.getFirstName(), invitation.getLastName(), invitation.getPhone(),
                roles, stores, invitation.getStatus().name(), invitation.getExpiresAt(), invitation.getInvitedBy(),
                invitation.getAcceptedMembershipId(), invitation.getDeliveryStatus(), invitation.getDeliveryAttempts(),
                invitation.getDeliveryErrorCode(), invitation.getCreatedAt(), invitation.getVersion(), responseSupported, true,
                invitation.getWorkingStart(), invitation.getWorkingEnd(), invitation.getWorkingTimeZone());
    }

    StaffInvitationResponse staffResponse(StaffInvitation invitation) {
        String name = merchants.findById(invitation.getMerchantId())
                .map(merchant -> merchant.displayName()).orElse("Doanh nghiệp");
        return staffResponse(invitation, name);
    }

    StoreInvitationResponse storeResponse(StoreInvitation invitation, String merchantId) {
        return storeResponse(invitation, merchantId, true);
    }

    StoreInvitationResponse storeResponse(StoreInvitation invitation, String merchantId, boolean responseSupported) {
        return new StoreInvitationResponse(invitation.getInvitationId(), invitation.getStoreId(), merchantId,
                invitation.getStatus(), invitation.getExpiresAt(), invitation.getCanonicalRecipientId(),
                invitation.getVersion(), responseSupported, true, invitation.getWorkingStart(), invitation.getWorkingEnd(),
                invitation.getWorkingTimeZone(), invitation.getPhone());
    }

    /**
     * Caller phải có MEMBERSHIP_DIRECTORY; Store scope chưa có bộ lọc danh sách an
     * toàn.
     */
    public Page<StaffInvitationResponse> listStaff(Pageable pageable) {
        var actor = actors.current();
        if (actor == null || actor.merchantId() == null
                || !List.of("GROUP", "MERCHANT", "BUSINESS").contains(actor.membershipScope())) {
            throw new BusinessException("INVITATION_SCOPE_DENIED", HttpStatus.FORBIDDEN);
        }
        workspaces.requireMerchant(actor, actor.merchantId(), true);
        String merchantName = merchants.findById(actor.merchantId())
                .map(merchant -> merchant.displayName()).orElse("Doanh nghiệp");
        return staffInvitations.findByMerchantId(actor.merchantId(), pageable)
                .map(invitation -> staffResponse(invitation, merchantName));
    }

    public StaffInvitationResponse inspectStaff(String invitationId, String token) {
        StaffInvitation invitation = staffInvitations.findById(invitationId).orElseThrow(this::invalidInvitation);
        requireRecipient(invitation.getEmail(), token, invitation.getTokenHash());
        requireUnexpired(invitation.getExpiresAt());
        String merchantName = merchants.findById(invitation.getMerchantId())
                .map(merchant -> merchant.displayName()).orElse("Doanh nghiệp");
        boolean eligible = eligibility.eligibleBySubject(identities.currentVerified().userId());
        return staffResponse(invitation, merchantName, eligible);
    }

    public StoreInvitationResponse inspectStore(String invitationId, String token) {
        StoreInvitation invitation = storeInvitations.findById(invitationId).orElseThrow(this::invalidInvitation);
        // Xác thực token + email đã xác minh trước khi xét hết hạn, để không
        // lộ trạng thái hết hạn cho người không phải người nhận (410 chỉ sau
        // khi đã chứng minh đúng người nhận).
        requireRecipient(invitation.getEmail(), token, invitation.getTokenHash());
        requireUnexpired(invitation.getExpiresAt());
        var binding = bindings.findActiveAssignmentByStoreId(invitation.getStoreId())
                .orElseThrow(this::invalidInvitation);
        boolean eligible = eligibility.eligibleBySubject(identities.currentVerified().userId());
        return storeResponse(invitation, binding.merchantId(), eligible);
    }
}
