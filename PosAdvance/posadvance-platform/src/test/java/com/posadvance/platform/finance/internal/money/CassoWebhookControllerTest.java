package com.posadvance.platform.finance.internal.money;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.posadvance.platform.common.exception.BusinessException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

class CassoWebhookControllerTest {
    private static final String TEST_KEY = "synthetic-unit-test-key";
    private static final Instant NOW = Instant.parse("2026-12-13T00:00:00Z");

    @Test
    void validatesCanonicalEnvelopeAndRejectsTampering() throws Exception {
        Mac mac = Mac.getInstance("HmacSHA512");
        mac.init(new SecretKeySpec(TEST_KEY.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
        long timestamp = NOW.toEpochMilli();
        String message = timestamp + ".{\"data\":{\"amount\":1000,\"id\":9},\"error\":0}";
        String header = "t=" + timestamp + ",v1="
                + HexFormat.of().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));

        assertTrue(CassoWebhookController.validSignature(
                Map.of("error", 0, "data", Map.of("id", 9, "amount", 1000)), header, TEST_KEY, NOW));
        assertFalse(CassoWebhookController.validSignature(
                Map.of("error", 0, "data", Map.of("id", 9, "amount", 1001)), header, TEST_KEY, NOW));
        assertFalse(CassoWebhookController.validSignature(
                Map.of("error", 0, "data", Map.of("id", 9, "amount", 1000)), header, TEST_KEY, NOW.plusSeconds(86401)));
    }

    @Test
    void disabledOrUnsignedIngressCannotCallFinance() {
        var webhook = mock(CassoWebhookService.class);
        var disabled = new CassoWebhookController(webhook, "", "", "");
        var configured = new CassoWebhookController(webhook, TEST_KEY, "merchant", "account");
        byte[] payload = "{}".getBytes(StandardCharsets.UTF_8);

        assertThrows(BusinessException.class, () -> disabled.accept(null, payload));
        assertThrows(BusinessException.class, () -> configured.accept(null, payload));
        verifyNoInteractions(webhook);
    }
}
