package com.posadvance.platform.finance.internal.debt;

import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.finance.api.FinancePermissions;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

/** FIN-07 API sổ nợ khách, Merchant chỉ từ WorkingContext. */
@RestController
@RequestMapping("/api/v1/finance/customer-debt")
public class CustomerDebtController {
    private final CustomerDebtService service;
    private final CurrentActorContextProvider actors;
    public CustomerDebtController(CustomerDebtService service, CurrentActorContextProvider actors) {
        this.service = service; this.actors = actors;
    }
    public record RecordRequest(UUID customerId, UUID orderId, String entryType, BigDecimal amount,
                                String idempotencyKey, String note, UUID moneyAccountId) { }

    @GetMapping("/balances")
    @RequirePermission(action = FinancePermissions.PAYMENT_DIRECTORY, resourceType = "FINANCE")
    public List<CustomerDebtService.Balance> balances() {
        return service.balances(actors.current().merchantId());
    }

    @GetMapping("/{customerId}/entries")
    @RequirePermission(action = FinancePermissions.PAYMENT_DIRECTORY, resourceType = "FINANCE")
    public List<CustomerDebtService.Entry> entries(@PathVariable UUID customerId) {
        return service.entries(actors.current().merchantId(), customerId);
    }

    @PostMapping("/entries")
    @RequirePermission(action = FinancePermissions.PAYMENT_OPERATION, resourceType = "FINANCE")
    public CustomerDebtService.RecordResult record(@RequestBody RecordRequest r) {
        var actor = actors.current();
        if ("REPAYMENT".equals(r.entryType())) {
            var result = service.repay(actor.merchantId(), actor.membershipId(), r.customerId(),
                    r.moneyAccountId(), r.amount(), r.idempotencyKey(), r.note());
            return new CustomerDebtService.RecordResult(result.entryId(), result.balance(), result.duplicate());
        }
        return service.record(actor.merchantId(), actor.membershipId(), r.customerId(), r.orderId(),
                r.entryType(), r.amount(), r.idempotencyKey(), r.note());
    }
}
