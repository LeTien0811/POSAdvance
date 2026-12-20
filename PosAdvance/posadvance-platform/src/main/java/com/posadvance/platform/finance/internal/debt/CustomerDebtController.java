package com.posadvance.platform.finance.internal.debt;

import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.finance.api.CustomerDebtApi;
import com.posadvance.platform.finance.api.FinancePermissions;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

/** FIN-07 API sổ nợ khách, Merchant chỉ từ WorkingContext. BCR-02: trả nợ
 *  bắt buộc allocations thủ công theo khoản nợ gốc đã chọn. */
@RestController
@RequestMapping("/api/v1/finance/customer-debt")
public class CustomerDebtController {
    private final CustomerDebtService service;
    private final CurrentActorContextProvider actors;
    public CustomerDebtController(CustomerDebtService service, CurrentActorContextProvider actors) {
        this.service = service; this.actors = actors;
    }
    public record AllocationRequest(UUID chargeEntryId, BigDecimal amount) { }
    public record RecordRequest(UUID customerId, UUID orderId, String entryType, BigDecimal amount,
                                String idempotencyKey, String note, UUID moneyAccountId,
                                String currency, List<AllocationRequest> allocations) { }

    @GetMapping("/balances")
    @RequirePermission(action = FinancePermissions.PAYMENT_DIRECTORY, resourceType = "FINANCE")
    public List<CustomerDebtService.Balance> balances(
            @RequestParam(defaultValue = "false") boolean includeSettled) {
        return service.balances(UUID.fromString(actors.current().merchantId()), includeSettled);
    }

    @GetMapping("/{customerId}/entries")
    @RequirePermission(action = FinancePermissions.PAYMENT_DIRECTORY, resourceType = "FINANCE")
    public List<CustomerDebtService.Entry> entries(@PathVariable UUID customerId) {
        return service.entries(UUID.fromString(actors.current().merchantId()), customerId);
    }

    /** Khoản nợ còn mở (gốc/đã phân bổ/còn lại) để chọn phân bổ thủ công. */
    @GetMapping("/{customerId}/open-obligations")
    @RequirePermission(action = FinancePermissions.PAYMENT_DIRECTORY, resourceType = "FINANCE")
    public List<CustomerDebtService.OpenObligation> openObligations(@PathVariable UUID customerId) {
        return service.openObligations(UUID.fromString(actors.current().merchantId()), customerId);
    }

    /** Entry giảm nợ lịch sử chưa phân bổ: phải đối soát trước khi thu tiếp. */
    @GetMapping("/{customerId}/legacy-unallocated")
    @RequirePermission(action = FinancePermissions.PAYMENT_DIRECTORY, resourceType = "FINANCE")
    public List<CustomerDebtService.LegacyUnallocatedEntry> legacyUnallocated(
            @PathVariable UUID customerId) {
        return service.legacyUnallocated(UUID.fromString(actors.current().merchantId()), customerId);
    }

    public record LegacyAllocationRequest(List<AllocationRequest> allocations) { }

    /** Đối soát thủ công một entry legacy vào các CHARGE do người dùng chọn. */
    @PostMapping("/{customerId}/legacy-unallocated/{entryId}/allocations")
    @RequirePermission(action = FinancePermissions.PAYMENT_OPERATION, resourceType = "FINANCE")
    public CustomerDebtService.RecordResult allocateLegacy(
            @PathVariable UUID customerId, @PathVariable UUID entryId,
            @RequestBody LegacyAllocationRequest r) {
        var actor = actors.current();
        var allocations = r.allocations() == null ? null
                : r.allocations().stream()
                        .map(a -> new CustomerDebtApi.Allocation(a.chargeEntryId(), a.amount()))
                        .toList();
        return service.allocateLegacyEntry(UUID.fromString(actor.merchantId()),
                UUID.fromString(actor.membershipId()), customerId, entryId, allocations);
    }

    @PostMapping("/entries")
    @RequirePermission(action = FinancePermissions.PAYMENT_OPERATION, resourceType = "FINANCE")
    public CustomerDebtService.RecordResult record(@RequestBody RecordRequest r) {
        var actor = actors.current();
        if (r.currency() != null && !"VND".equals(r.currency()))
            throw new IllegalArgumentException("BCR-02: tiền tệ không hợp lệ");
        if ("REPAYMENT".equals(r.entryType())) {
            var allocations = r.allocations() == null ? null
                    : r.allocations().stream()
                            .map(a -> new CustomerDebtApi.Allocation(a.chargeEntryId(), a.amount()))
                            .toList();
            var result = service.repay(UUID.fromString(actor.merchantId()),
                    UUID.fromString(actor.membershipId()), r.customerId(),
                    r.moneyAccountId(), r.amount(), r.idempotencyKey(), r.note(), allocations);
            return new CustomerDebtService.RecordResult(result.entryId(), result.balance(),
                    result.duplicate(), result.closedOrderIds());
        }
        return service.record(UUID.fromString(actor.merchantId()), UUID.fromString(actor.membershipId()),
                r.customerId(), r.orderId(), r.entryType(), r.amount(), r.idempotencyKey(), r.note());
    }
}
