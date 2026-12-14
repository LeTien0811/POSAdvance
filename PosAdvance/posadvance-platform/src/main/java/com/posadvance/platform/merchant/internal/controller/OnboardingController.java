package com.posadvance.platform.merchant.internal.controller;

import com.posadvance.platform.common.ratelimit.RateLimit;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.merchant.internal.dto.GroupSetupWizardRequest;
import com.posadvance.platform.merchant.internal.dto.SetupWizardRequest;
import com.posadvance.platform.merchant.internal.service.TaxLookupService;
import com.posadvance.platform.merchant.internal.service.event.MerchantOperatorRegistrationService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/merchants")
@RequiredArgsConstructor
@Slf4j
public class OnboardingController {
    private final MerchantOperatorRegistrationService merchantRegistrationService;
    private final TaxLookupService taxLookupService;

    @GetMapping("/tax-lookup")
    @RateLimit(value = "tax-lookup", limit = 3, period = 60)
    public ResponseEntity<TaxLookupService.VietQrBusinessData> lookupTax(@RequestParam String taxCode) {
        log.info("Yêu cầu tra cứu mã số thuế: {}", taxCode);
        TaxLookupService.VietQrBusinessData result = taxLookupService.lookupTaxId(taxCode);
        if (result == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
        return ResponseEntity.ok(result);
    }

    @PostMapping("/setup-wizard/group")
    @RateLimit(value = "merchant-register", limit = 3, period = 60)
    public ResponseEntity<MerchantOperatorRegistrationService.GroupSetupResult> registerGroup(
            @Valid @RequestBody GroupSetupWizardRequest request,
            @RequestHeader("Idempotency-Key") UUID key) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(merchantRegistrationService.registerGroupOwner(request, key));
    }

    @PostMapping("/setup-wizard")
    @RateLimit(value = "merchant-register", limit = 3, period = 60)
    public ResponseEntity<Map<String, String>> register(@Valid @RequestBody SetupWizardRequest request) {
        Jwt jwt = SecurityUtils.requireAuthenticatedJwt();
        SecurityUtils.requireVerifiedEmail();

        merchantRegistrationService.registerWizardOwner(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("message", "Merchant Setups successfully"));
    }
}
