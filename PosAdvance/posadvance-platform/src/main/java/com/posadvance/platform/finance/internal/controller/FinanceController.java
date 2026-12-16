package com.posadvance.platform.finance.internal.controller;

import com.posadvance.platform.accounting.api.tax.TaxPermissions;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.finance.internal.entity.MerchantBankAccount;
import com.posadvance.platform.finance.internal.service.BankConfigurationService;
import com.posadvance.platform.finance.internal.service.TaxAndDashboardService;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.LinkedHashMap;
import com.posadvance.platform.common.exception.BusinessException;

@RestController
@RequestMapping({"/api/v1/finances", "/api/v1/finances/"})
@RequiredArgsConstructor
@Slf4j
public class FinanceController {

    private final BankConfigurationService bankConfigurationService;
    private final TaxAndDashboardService taxAndDashboardService;
    private final MerchantQueryApi merchantQueryApi;

    @PostMapping("/banks")
    @com.posadvance.platform.common.security.RequirePermission(action = com.posadvance.platform.finance.api.FinancePermissions.PAYMENT_CONFIGURATION, resourceType = "FINANCE")
    public ResponseEntity<?> configureBank(@RequestBody Map<String, String> payload) {
        String merchantId = SecurityUtils.getCurrentMerchantIdOptional();
        if (merchantId == null || merchantId.trim().isEmpty()) {
            return ResponseEntity.badRequest().body("Không tìm thấy thông tin xác thực Merchant của bạn");
        }

        String storeId = payload.get("storeID");
        if (storeId == null || storeId.isBlank()) {
            storeId = payload.get("storeId");
        }
        if (storeId == null || storeId.isBlank()) {
            return ResponseEntity.badRequest().body("storeId không được để trống");
        }

        if (!merchantQueryApi.isStoreActive(merchantId, storeId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body("Cửa hàng không tồn tại hoặc không thuộc quyền quản trị của Merchant: " + storeId);
        }

        MerchantBankAccount account = bankConfigurationService.configureBank(
                storeId,
                payload.get("bankCode"),
                payload.get("bankAccountNumber"),
                payload.get("bankAccountName"));

        return ResponseEntity.ok(Map.of(
                "id", account.getId() != null ? account.getId().toString() : "",
                "storeId", account.getStoreId(),
                "bankCode", account.getBankCode(),
                "bankAccountNumberMasked", maskAccountNumber(account.getBankAccountNumber()),
                "bankAccountName", account.getBankAccountName(),
                "payosStatus", account.getPayosStatus().name()
        ));
    }

    @GetMapping("/taxes/{storeID}")
    @RequirePermission(action = TaxPermissions.TAX_REPORT, resourceType = "FINANCE", storeIdParam = "storeID")
    public ResponseEntity<?> getTaxes(@PathVariable String storeID) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        if (storeID == null || storeID.isBlank() || !merchantQueryApi.isStoreActive(merchantId, storeID)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Cửa hàng không tồn tại hoặc không thuộc quyền quản trị của Merchant: " + storeID));
        }
        return ResponseEntity.ok(taxAndDashboardService.getTaxHistory(storeID));
    }

    @GetMapping("/payment-settings/{storeID}")
    @RequirePermission(action = com.posadvance.platform.finance.api.FinancePermissions.PAYMENT_DIRECTORY,
            resourceType = "FINANCE", storeIdParam = "storeID")
    public ResponseEntity<?> getPaymentSettings(@PathVariable String storeID) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        if (storeID == null || storeID.isBlank() || !merchantQueryApi.isStoreActive(merchantId, storeID)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Bạn không có quyền truy cập thông tin cấu hình cửa hàng này: " + storeID));
        }

        try {
            MerchantBankAccount account = bankConfigurationService.getBankConfig(storeID);
            Map<String,Object> settings = new LinkedHashMap<>();
            settings.put("storeId", storeID);
            settings.put("bankCode", account.getBankCode());
            settings.put("bankAccountNumberMasked", maskAccountNumber(account.getBankAccountNumber()));
            settings.put("payosStatus", account.getPayosStatus().name());
            return ResponseEntity.ok(settings);
        } catch (BusinessException e) {
            if (e.getStatus() != HttpStatus.NOT_FOUND) throw e;
            return ResponseEntity.ok(Map.of("storeId", storeID, "payosStatus", "UNLINKED"));
        }
    }

    private String maskAccountNumber(String accountNumber) {
        if (accountNumber == null || accountNumber.isBlank()) {
            return null;
        }
        String clean = accountNumber.trim();
        if (clean.length() <= 4) {
            return "****";
        }
        return "**** **** " + clean.substring(clean.length() - 4);
    }
}
