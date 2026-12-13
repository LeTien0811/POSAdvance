package com.posadvance.platform.membership.api.invitation;

import java.util.Locale;
import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Pure shared rules. Native domain adapters retain persistence, locking,
 * acceptance and grants.
 */
public final class InvitationIdentityRules {
    private InvitationIdentityRules() {
    }

    public static String normalizedEmail(String value) {
        if (value == null || value.isBlank())
            throw new BusinessException("INVITATION_EMAIL_REQUIRED", HttpStatus.BAD_REQUEST);
        return value.trim().toLowerCase(Locale.ROOT);
    }
}
