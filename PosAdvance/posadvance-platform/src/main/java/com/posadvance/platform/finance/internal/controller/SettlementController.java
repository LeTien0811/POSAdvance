package com.posadvance.platform.finance.internal.controller;

import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.finance.internal.service.SettlementService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping({"/api/v1/settlements", "/api/v1/settlements/"})
@RequiredArgsConstructor
public class SettlementController {

    private final SettlementService settlementService;

    @GetMapping("/overview/{storeID}")
    public ResponseEntity<?> getSettlementOverview(
            @PathVariable String storeID,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        if (startDate != null || endDate != null) throw new com.posadvance.platform.common.exception.BusinessException(
                "Dùng API reconciliation để lọc kỳ; overview legacy chưa hỗ trợ kỳ tùy chọn",org.springframework.http.HttpStatus.BAD_REQUEST);
        return ResponseEntity.ok(settlementService.getOverview(storeID));
    }

    @GetMapping("/ledger")
    public ResponseEntity<?> getLedgerHistory(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String storeId,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String method) {
        return ResponseEntity.ok(settlementService.getLedgerHistory(storeId, page, size, search, method));
    }
}
