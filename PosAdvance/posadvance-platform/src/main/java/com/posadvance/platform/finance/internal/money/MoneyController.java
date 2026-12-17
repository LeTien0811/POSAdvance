package com.posadvance.platform.finance.internal.money;

import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.finance.api.FinancePermissions;
import com.posadvance.platform.finance.api.MoneyMovementApi;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

/**
 * API MoneyAccount/cashbook thủ công/transfer. Merchant/Store lấy từ
 * WorkingContext đã xác minh, không tin tenant ID client khai. Cash shift là
 * tùy chọn (module shift hiện hữu) — cashbook hoạt động không cần mở ca.
 */
@RestController
@RequestMapping("/api/v1/finance/money")
public class MoneyController {
    private final MoneyAccountService accountService;
    private final MoneyMovementConfirmService confirmService;
    private final CurrentActorContextProvider actors;

    public MoneyController(MoneyAccountService accountService, MoneyMovementConfirmService confirmService,
                           CurrentActorContextProvider actors) {
        this.accountService = accountService;
        this.confirmService = confirmService;
        this.actors = actors;
    }

    public record CreateAccountRequest(String storeId, MoneyMovementApi.AccountType type, String name,
                                       String currency, String provider, String providerAccountRef) { }
    public record CashbookRequest(UUID accountId, MoneyMovementApi.Direction direction, BigDecimal amount,
                                  String currency, String idempotencyKey, String reference,
                                  UUID obligationId, String note) { }
    public record TransferRequest(UUID fromAccountId, UUID toAccountId, BigDecimal amount, BigDecimal fee,
                                  String currency, String idempotencyKey) { }

    @PostMapping("/accounts")
    @RequirePermission(action = FinancePermissions.PAYMENT_CONFIGURATION, resourceType = "FINANCE")
    public MoneyAccount createAccount(@RequestBody CreateAccountRequest request) {
        var actor = actors.current();
        return accountService.create(actor.merchantId(), request.storeId(), request.type(), request.name(),
                request.currency(), request.provider(), request.providerAccountRef());
    }

    public record PosCashAccount(UUID id, String name, String storeId, String accountType, String status) { }

    /** DEC-QA-10/B04: quỹ tiền mặt tối thiểu cho xác nhận đơn của mình, không số dư. */
    @GetMapping("/pos-cash-accounts")
    @RequirePermission(action = "ORDER_PAYMENT_CONFIRM_OWN,ORDER_PAYMENT_CONFIRM", resourceType = "FINANCE")
    public List<PosCashAccount> posCashAccounts() {
        var actor = actors.current();
        return accountService.list(actor.merchantId()).stream()
                .filter(a -> "ACTIVE".equals(a.getStatus()) && "CASH".equals(a.getAccountType())
                        && "VND".equals(a.getCurrency()))
                .filter(a -> a.getStoreId() == null || a.getStoreId().equals(actor.storeId()))
                .map(a -> new PosCashAccount(a.getId(), a.getName(), a.getStoreId(), a.getAccountType(), a.getStatus()))
                .toList();
    }

    @GetMapping("/accounts")
    @RequirePermission(action = FinancePermissions.PAYMENT_DIRECTORY, resourceType = "FINANCE")
    public List<MoneyAccount> listAccounts() {
        return accountService.list(actors.current().merchantId());
    }

    /** Ghi sổ tiền mặt thủ công độc lập (không cần order/ca). */
    @PostMapping("/cashbook")
    @RequirePermission(action = FinancePermissions.PAYMENT_OPERATION, resourceType = "FINANCE")
    public MoneyMovementApi.ConfirmResult cashbook(@RequestBody CashbookRequest request) {
        var actor = actors.current();
        return confirmService.confirm(actor.merchantId(), actor.membershipId(),
                new MoneyMovementApi.ConfirmCommand(request.accountId(), request.direction(), request.amount(),
                        request.currency(), MoneyMovementApi.SourceType.MANUAL, request.idempotencyKey(),
                        request.reference(), request.obligationId(), request.note()));
    }

    @PostMapping("/transfers")
    @RequirePermission(action = FinancePermissions.PAYMENT_OPERATION, resourceType = "FINANCE")
    public UUID transfer(@RequestBody TransferRequest request) {
        var actor = actors.current();
        return confirmService.transfer(actor.merchantId(), actor.membershipId(), request.fromAccountId(),
                request.toAccountId(), request.amount(), request.fee(), request.currency(), request.idempotencyKey());
    }

    /** Tra cứu kết quả theo idempotencyKey (BCR-01 Option A), chỉ đọc, scope Merchant từ WorkingContext. */
    @GetMapping("/outcome")
    @RequirePermission(action = FinancePermissions.PAYMENT_OPERATION, resourceType = "FINANCE")
    public MoneyMovementConfirmService.Outcome outcome(@RequestParam String idempotencyKey) {
        return confirmService.outcome(actors.current().merchantId(), idempotencyKey);
    }

    @PostMapping("/transfers/{idempotencyKey}/confirm-receipt")
    @RequirePermission(action = FinancePermissions.PAYMENT_OPERATION, resourceType = "FINANCE")
    public MoneyMovementApi.ConfirmResult confirmReceipt(@PathVariable String idempotencyKey) {
        var actor = actors.current();
        return confirmService.confirmTransferReceipt(actor.merchantId(), actor.membershipId(), idempotencyKey);
    }
}
