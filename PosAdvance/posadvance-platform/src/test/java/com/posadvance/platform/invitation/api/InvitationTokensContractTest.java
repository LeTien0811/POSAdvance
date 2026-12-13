package com.posadvance.platform.invitation.api;

import com.posadvance.platform.membership.api.invitation.InvitationIdentityRules;
import com.posadvance.platform.membership.api.invitation.InvitationTokens;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InvitationTokensContractTest {
    @Test
    void hashAndGenerationRemainCompatibleWithoutStoringRawToken() {
        var tokens = new InvitationTokens("synthetic-fixture-key-longer-than-32-characters");
        var token = tokens.deliveryToken("invite", "generation");
        assertTrue(tokens.matches(token, tokens.hash(token)));
        assertFalse(tokens.matches(tokens.deliveryToken("invite", "new-generation"), tokens.hash(token)));
        assertNotEquals(token, tokens.hash(token));
    }

    @Test
    void missingKeyFailsClosed() {
        assertThrows(IllegalStateException.class, () -> new InvitationTokens("").deliveryToken("invite", "generation"));
    }

    @Test
    void emailNormalizationReusesLocaleIndependentRule() {
        assertEquals("user@example.invalid", InvitationIdentityRules.normalizedEmail(" User@Example.invalid "));
    }
}
