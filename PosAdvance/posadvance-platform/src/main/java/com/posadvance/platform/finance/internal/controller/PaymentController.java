package com.posadvance.platform.finance.internal.controller;

import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.finance.internal.dto.PaymentSearchRequest;
import com.posadvance.platform.finance.internal.dto.PaymentSearchResponse;
import com.posadvance.platform.finance.internal.service.PaymentSearchService;
import jakarta.validation.Valid;
import com.posadvance.platform.finance.internal.exception.TransactionNotFoundException;
import com.posadvance.platform.finance.internal.service.PaymentService;
import com.posadvance.platform.finance.internal.service.WebhookService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import vn.payos.model.webhooks.Webhook;

import java.math.BigDecimal;
import java.util.Map;

@RestController
@RequestMapping({ "/api/v1/payments", "/api/v1/payments/" })
@RequiredArgsConstructor
@Slf4j
public class PaymentController {

    private final PaymentService paymentService;
    private final WebhookService webhookService;
    private final PaymentSearchService paymentSearchService;

    @GetMapping
    public Page<PaymentSearchResponse> getListTransaction(@Valid @ModelAttribute PaymentSearchRequest request) {
        return paymentSearchService.search(request);
    }

    @PostMapping("/qr-code")
    public ResponseEntity<Map<String, String>> generateQrCode(@RequestBody Map<String, Object> payload) {
        String storeId = (String) payload.get("storeID");
        if (storeId == null || storeId.isBlank()) {
            storeId = (String) payload.get("storeId");
        }
        if (storeId == null || storeId.isBlank()) {
            storeId = SecurityUtils.getCurrentStoreId();
        }
        String orderId = (String) payload.get("orderId");
        BigDecimal amount = new BigDecimal(payload.get("amount").toString());

        String qrUrl = paymentService.generateQrCode(storeId, orderId, amount);
        return ResponseEntity.ok(Map.of("url", qrUrl));
    }

    @PostMapping("/webhook")
    public ResponseEntity<Map<String, Object>> handleWebhook(@RequestBody Webhook webhookPayload) {
        try {
            webhookService.processWebhook(webhookPayload);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (TransactionNotFoundException e) {
            log.warn("Webhook processing for unknown transaction: {}", e.getMessage());
            return ResponseEntity.ok(Map.of("success", true, "message", "Ignored unknown transaction (Test webhook)"));
        } catch (com.posadvance.platform.finance.internal.exception.WebhookVerificationException e) {
            log.warn("Webhook verification failed: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("success", false, "error", e.getMessage()));
        } catch (Exception e) {
            log.error("Webhook internal/transient error: {}", e.getMessage(), e);
            return ResponseEntity.status(org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("success", false, "error", e.getMessage()));
        }
    }
}
