package com.posadvance.platform.membership.internal.dto.invitation;

public record InvitationDraftResponse(String draftId, String merchantId, String storeId, String status,
        Long version, String sentInvitationId) {
}
