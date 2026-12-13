package com.posadvance.platform.membership.api.working;

import com.posadvance.platform.common.context.MembershipDomain;

/** Identifies the invitation being accepted. The writer derives the assignment from stored evidence. */
public record JoinWorkingRequest(String invitationId, MembershipDomain invitationDomain, String token) {
    @Override
    public String toString() {
        return "JoinWorkingRequest[invitationId=" + invitationId + ", invitationDomain=" + invitationDomain + "]";
    }
}
