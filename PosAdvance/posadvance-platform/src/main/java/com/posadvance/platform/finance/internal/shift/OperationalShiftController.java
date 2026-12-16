package com.posadvance.platform.finance.internal.shift;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/operational-shifts")
@RequiredArgsConstructor
public class OperationalShiftController {
    private final OperationalShiftService service;

    public record Open(
            @NotBlank String storeId,
            @NotBlank String membershipId,
            @NotBlank String membershipDomain,
            @NotNull OffsetDateTime authorizedUntil) {}

    public record Extend(
            @NotBlank String storeId,
            @NotNull @PositiveOrZero Long version,
            @NotNull OffsetDateTime authorizedUntil,
            @NotBlank @Size(max = 1000) String reason) {}

    public record Change(@NotBlank String storeId, @NotNull @PositiveOrZero Long version, UUID cashShiftId) {}

    @GetMapping("/me")
    public OperationalShiftService.Status own(@RequestParam String storeId) {
        return service.own(storeId);
    }

    @GetMapping("/staff")
    public List<OperationalShiftService.Staff> staff(@RequestParam String storeId) {
        return service.staff(storeId);
    }

    @GetMapping
    public List<OperationalShiftService.ShiftView> list(
            @RequestParam String storeId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "false") boolean backlogOnly) {
        return service.list(storeId, page, backlogOnly);
    }

    @PostMapping
    public OperationalShiftService.ShiftView open(
            @Valid @RequestBody Open command,
            @RequestHeader(value = "Idempotency-Key", required = false) String requestId) {
        return service.openShift(
                command.storeId(), command.membershipId(), command.membershipDomain(),
                command.authorizedUntil(), requestId);
    }

    @PostMapping("/{id}/extend")
    public OperationalShiftService.ShiftView extend(
            @PathVariable UUID id,
            @Valid @RequestBody Extend command,
            @RequestHeader(value = "Idempotency-Key", required = false) String requestId) {
        return service.extendShift(
                command.storeId(), id, command.version(), command.authorizedUntil(),
                command.reason(), requestId);
    }

    @GetMapping("/{id}/extensions")
    public List<OperationalShiftStore.ExtensionAudit> extensions(
            @PathVariable UUID id,
            @RequestParam String storeId) {
        return service.listExtensions(storeId, id);
    }

    @PostMapping("/{id}/start-closing")
    public OperationalShiftService.ShiftView startClosing(@PathVariable UUID id, @Valid @RequestBody Change command) {
        return service.startClosing(command.storeId(), id, command.version());
    }

    @PostMapping("/{id}/close")
    public OperationalShiftService.ShiftView close(@PathVariable UUID id, @Valid @RequestBody Change command) {
        return service.close(command.storeId(), id, command.version(), command.cashShiftId());
    }

    public record CashPeriod(@NotBlank String storeId, @NotNull @PositiveOrZero Long version,
            @NotNull java.time.LocalDate date) {}

    public record CashCount(@NotBlank String storeId, @NotNull @PositiveOrZero Long version,
            @NotNull UUID cashShiftId, @NotNull @PositiveOrZero Long cashRevision,
            @NotNull @jakarta.validation.constraints.DecimalMin("0") java.math.BigDecimal counted,
            @NotBlank String reason, boolean lastCustomerHandled) {}

    @PostMapping("/{id}/cash-period")
    public CashShiftView reconciliation(@PathVariable UUID id, @Valid @RequestBody CashPeriod command) {
        return service.reconciliation(command.storeId(), id, command.version(), command.date());
    }

    @PostMapping("/{id}/cash-count")
    public CashShiftView count(@PathVariable UUID id, @Valid @RequestBody CashCount command,
            @RequestHeader("Idempotency-Key") UUID requestId) {
        return service.countAndLockCash(command.storeId(), id, command.version(), command.cashShiftId(),
                command.cashRevision(), command.counted(), command.reason(), command.lastCustomerHandled(), requestId);
    }
}
