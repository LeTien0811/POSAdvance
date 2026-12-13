package com.posadvance.platform.finance.internal.controller;
import com.posadvance.platform.finance.internal.dto.*;
import com.posadvance.platform.finance.internal.service.SettlementEvidenceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/settlements/reconciliation")
public class SettlementEvidenceController {
    private final SettlementEvidenceService service;
    @GetMapping public Page<SettlementEvidenceResponse> read(@Valid @ModelAttribute PaymentSearchRequest request) {
        return service.read(request);
    }
    @GetMapping("/export") public SettlementEvidenceService.Export export(@Valid @ModelAttribute PaymentSearchRequest request) {
        return service.export(request);
    }
}
