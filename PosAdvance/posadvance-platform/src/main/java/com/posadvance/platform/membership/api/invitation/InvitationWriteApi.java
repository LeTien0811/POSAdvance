package com.posadvance.platform.membership.api.invitation;

import com.posadvance.platform.common.context.MembershipDomain;

public interface InvitationWriteApi {
    /** Caller cung cấp token người nhận đã đăng nhập; chạy trong transaction ghi. */
    void accept(MembershipDomain domain, String invitationId, String token);

    void decline(MembershipDomain domain, String invitationId, String token);

    /** Store domain phải cung cấp storeId để kiểm tra phạm vi. */
    void revoke(MembershipDomain domain, String storeId, String invitationId, Long version);

    void reissue(MembershipDomain domain, String storeId, String invitationId, Long version);
    String resolveInvitationRecipient(MembershipDomain domain, String invitationId, String targetId, String subject);

    String reserveVerifiedInvitation(MembershipDomain domain, String invitationId, String targetId, String subject,
            String token);

    void clearInvitationRecipient(MembershipDomain domain, String invitationId);
}
