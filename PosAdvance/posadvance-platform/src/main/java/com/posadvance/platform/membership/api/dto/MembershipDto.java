package com.posadvance.platform.membership.api.dto;

import java.time.Instant;

/** Canonical identity metadata. Contact details remain internal. */
public record MembershipDto(
                String membershipId,
                String status,
                Instant createdAt,
                long version) {
}
