package com.posadvance.platform.finance.internal.controller;

import com.posadvance.platform.finance.internal.entity.MerchantBankAccount;
import com.posadvance.platform.finance.internal.service.BankConfigurationService;
import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.http.HttpStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping({"/api/v1/admin/payos", "/api/v1/admin/payos/"})
@RequiredArgsConstructor
public class AdminPayOSController {

    private final BankConfigurationService bankConfigurationService;

    @PostMapping("/{storeID}")
    public ResponseEntity<?> configurePayos(@PathVariable String storeID, @RequestBody Map<String, String> payload) {
        String clientId = credential(payload,"payosClientId","clientId");
        String apiKey = credential(payload,"payosApiKey","apiKey");
        String checksumKey = credential(payload,"payosChecksumKey","checksumKey");
        if (java.util.stream.Stream.of(clientId,apiKey,checksumKey).anyMatch(java.util.Objects::nonNull)
                && java.util.stream.Stream.of(clientId,apiKey,checksumKey).anyMatch(value -> value == null || value.isBlank()))
            throw new BusinessException("Provide all three nonblank PayOS credential fields",HttpStatus.BAD_REQUEST);
        MerchantBankAccount account = bankConfigurationService.configurePayos(
                storeID,
                clientId,
                apiKey,
                checksumKey);
        return ResponseEntity.ok(Map.of(
                "success", true,
                "storeId", storeID,
                "payosStatus", account.getPayosStatus().name()
        ));
    }

    private static String credential(Map<String,String> payload,String canonical,String alias) {
        String original=payload.get(canonical), alternative=payload.get(alias);
        if (original!=null && alternative!=null && !original.equals(alternative))
            throw new BusinessException("Conflicting PayOS credential aliases",HttpStatus.BAD_REQUEST);
        return original!=null?original:alternative;
    }
}
