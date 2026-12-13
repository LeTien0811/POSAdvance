package com.posadvance.platform.finance.internal.service;

import org.springframework.stereotype.Component;
import vn.payos.PayOS;
import vn.payos.model.webhooks.Webhook;
import vn.payos.model.webhooks.WebhookData;

/**
 * Component wrapping PayOS Webhook HMAC verification.
 * Facilitates unit and integration testing without mock static.
 */
@Component
public class PayOSWebhookVerifier {

    public WebhookData verify(Webhook webhookPayload, String clientId, String apiKey, String checksumKey) throws Exception {
        PayOS payOS = new PayOS(clientId, apiKey, checksumKey);
        return payOS.webhooks().verify(webhookPayload);
    }
}

