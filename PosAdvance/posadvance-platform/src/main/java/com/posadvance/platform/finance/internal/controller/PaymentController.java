package com.posadvance.platform.finance.internal.controller;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.finance.api.FinancePermissions;
import com.posadvance.platform.finance.internal.dto.PaymentSearchRequest;
import com.posadvance.platform.finance.internal.dto.PaymentSearchResponse;
import com.posadvance.platform.finance.internal.exception.PaymentForbiddenException;
import com.posadvance.platform.finance.internal.service.PaymentSearchService;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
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
    private final MerchantQueryApi merchantQueryApi;
    private final AuthorizationApi authorizationApi;

    @GetMapping
    public Page<PaymentSearchResponse> getListTransaction(@Valid @ModelAttribute PaymentSearchRequest request) {
        return paymentSearchService.search(request);
    }

    @PostMapping("/qr-code")
    @RequirePermission(action = FinancePermissions.PAYMENT_OPERATION, resourceType = "FINANCE")
    public ResponseEntity<Map<String, String>> generateQrCode(@RequestBody Map<String, Object> payload) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        String keycloakUserId = SecurityUtils.getCurrentKeycloakUserId();
        String storeId = (String) payload.get("storeID");
        if (storeId == null || storeId.isBlank()) {
            storeId = (String) payload.get("storeId");
        }
        if (storeId == null || storeId.isBlank()) {
            storeId = SecurityUtils.getCurrentStoreId();
        }
        if (storeId == null || storeId.isBlank() || !merchantQueryApi.isStoreActive(merchantId, storeId)) {
            throw new PaymentForbiddenException("Cửa hàng không tồn tại hoặc không thuộc quyền quản trị của Merchant");
        }
        AuthorizationDecisionDto storeAccess = authorizationApi.checkStoreAccess(keycloakUserId, storeId);
        if (storeAccess != null && !storeAccess.allowed()
                && "OPERATIONAL_SHIFT_REQUIRED".equals(storeAccess.reason())) {
            throw new com.posadvance.platform.common.exception.BusinessException(
                    "OPERATIONAL_SHIFT_REQUIRED", org.springframework.http.HttpStatus.FORBIDDEN);
        }
        if (storeAccess == null || !storeAccess.allowed() || !merchantId.equals(storeAccess.merchantId())) {
            throw new PaymentForbiddenException("Không có quyền khởi tạo QR thanh toán cho cửa hàng này");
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
