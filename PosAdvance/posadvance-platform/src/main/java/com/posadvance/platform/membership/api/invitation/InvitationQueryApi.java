package com.posadvance.platform.membership.api.invitation;

import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.membership.api.dto.InvitationFacts;
import java.util.Optional;

/** Caller phải kiểm tra quyền trước khi cung cấp dữ liệu lời mời. */
public interface InvitationQueryApi {
    Optional<InvitationFacts> findInvitation(MembershipDomain domain, String targetId, String invitationId);
}
