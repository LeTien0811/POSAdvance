package com.posadvance.platform.finance.internal.shift.web;

import com.posadvance.platform.finance.internal.shift.CashFundingService;
import com.posadvance.platform.finance.internal.shift.CashShiftStore;
import com.posadvance.platform.finance.internal.shift.CashShiftView;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.util.*;

@RestController
@RequestMapping("/api/v1/cash-shifts")
@RequiredArgsConstructor
public class CashFundingController {
    private final CashFundingService service;

    @ModelAttribute
    void privateResponse(jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    public record Propose(
            @NotBlank String kind,
            @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 15, fraction = 4) BigDecimal amount,
            @NotBlank @Pattern(regexp = "[A-Z]{3}") String currencyCode,
            @NotBlank @Size(max = 1000) String note) {
    }

    public record Confirm(
            @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 15, fraction = 4) BigDecimal receivedAmount) {
    }

    public record DefaultFloat(
            @Min(0) long revision,
            @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 15, fraction = 4) BigDecimal amount,
            @NotBlank @Pattern(regexp = "[A-Z]{3}") String currencyCode) {
    }

    @GetMapping("/{id}/funding")
    public List<CashShiftStore.Funding> list(@PathVariable UUID id) {
        return service.funding(id);
    }

    @PostMapping("/{id}/funding")
    public CashShiftStore.Funding propose(@PathVariable UUID id, @RequestHeader("Idempotency-Key") UUID key,
            @Valid @RequestBody Propose b) {
        return service.propose(id, key, b.kind(), b.amount(), b.currencyCode(), b.note());
    }

    @PostMapping("/{id}/funding/{fundingId}/confirm")
    public CashShiftView confirm(@PathVariable UUID id, @PathVariable UUID fundingId, @Valid @RequestBody Confirm b) {
        return service.confirm(id, fundingId, b.receivedAmount());
    }

    @GetMapping("/store/{storeId}/float-default")
    public Optional<CashShiftStore.FloatDefault> configuration(@PathVariable String storeId) {
        return service.configuration(storeId);
    }

    @PutMapping("/store/{storeId}/float-default")
    public CashShiftStore.FloatDefault configure(@PathVariable String storeId, @Valid @RequestBody DefaultFloat b) {
        return service.configure(storeId, b.revision(), b.amount(), b.currencyCode());
    }
}
