package com.posadvance.platform.membership.api.invitation;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

@Component
public class InvitationTokens {
    private final String key;

    public InvitationTokens(@Value("${staff.invitation.token-key:}") String key) {
        this.key = key;
    }

    public boolean configured() {
        return key != null && key.length() >= 32;
    }

    public String deliveryToken(String id, String generation) {
        if (!configured())
            throw new IllegalStateException("INVITATION_TOKEN_KEY_NOT_CONFIGURED");
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal((id + ":" + generation).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Invitation token cryptography unavailable", ex);
        }
    }

    public String hash(String token) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public boolean matches(String token, String expected) {
        return token != null && expected != null && MessageDigest
                .isEqual(hash(token).getBytes(StandardCharsets.US_ASCII), expected.getBytes(StandardCharsets.US_ASCII));
    }
}
