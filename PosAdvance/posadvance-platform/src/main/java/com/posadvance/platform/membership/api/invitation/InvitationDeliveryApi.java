package com.posadvance.platform.membership.api.invitation;

/** Nội bộ: chỉ xếp thư khi receipt của lời mời đã được ghi APPLIED. */
public interface InvitationDeliveryApi {
    void enqueueApprovedInvitation(String commandType, String invitationId);
}
