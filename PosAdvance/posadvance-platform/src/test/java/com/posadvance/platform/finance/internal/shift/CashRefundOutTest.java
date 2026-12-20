package com.posadvance.platform.finance.internal.shift;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.finance.api.CashRefundApi;
import com.posadvance.platform.finance.api.MoneyMovementApi;
import com.posadvance.platform.finance.api.query.CashRefundApprovalLookup;
import com.posadvance.platform.finance.api.query.PaymentOrderLookup;
import com.posadvance.platform.finance.api.query.PaymentOrderSnapshot;
import com.posadvance.platform.finance.internal.money.MoneyAccount;
import com.posadvance.platform.finance.internal.money.MoneyAccountRepository;
import com.posadvance.platform.finance.internal.money.MoneyMovement;
import com.posadvance.platform.finance.internal.money.MoneyMovementRepository;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

/**
 * Chi hoan tien mat phai ghi dung mot MoneyMovement OUT tu quy da nhan
 * tien mat goc, cung transaction voi giao dich hoan + dong chi ca.
 */
class CashRefundOutTest {
    private final UUID caseId = UUID.randomUUID();
    private final UUID allocationId = UUID.randomUUID();
    private final UUID accountId = UUID.randomUUID();
    private final UUID shiftId = UUID.randomUUID();
    private PaymentOrderLookup orders;
    private CashRefundApprovalLookup approvals;
    private CashShiftStore store;
    private CashFundingService funds;
    private CurrentActorContextProvider actors;
    private MerchantQueryApi merchants;
    private MoneyMovementApi moneyApi;
    private MoneyMovementRepository movements;
    private MoneyAccountRepository accounts;
    private CashRefundService service;

    @BeforeEach
    void setUp() {
        orders = mock(PaymentOrderLookup.class);
        approvals = mock(CashRefundApprovalLookup.class);
        store = mock(CashShiftStore.class);
        funds = mock(CashFundingService.class);
        actors = mock(CurrentActorContextProvider.class);
        merchants = mock(MerchantQueryApi.class);
        moneyApi = mock(MoneyMovementApi.class);
        movements = mock(MoneyMovementRepository.class);
        accounts = mock(MoneyAccountRepository.class);
        CurrentActorContext actor = mock(CurrentActorContext.class);
        when(actor.keycloakUserId()).thenReturn("owner-1");
        when(actor.membershipId()).thenReturn("membership-1");
        when(actor.merchantId()).thenReturn("merchant-1");
        when(funds.require("merchant-1", "store-1", caseId.toString(), "SALES_REFUND_EXECUTE"))
                .thenReturn(actor);
        when(actors.current()).thenReturn(actor);
        when(merchants.findStoreTimeZone("merchant-1", "store-1"))
                .thenReturn(Optional.of("Asia/Ho_Chi_Minh"));
        when(orders.lockForPayment("order-1", "store-1")).thenReturn(Optional.of(
                new PaymentOrderSnapshot("order-1", "merchant-1", "store-1",
                        new BigDecimal("110000"), "COMPLETED", Instant.now(), "DH1",
                        "CASH", null, "owner-1", "VND")));
        when(approvals.lock(caseId, "merchant-1", "store-1")).thenReturn(Optional.of(
                new CashRefundApprovalLookup.Approval(caseId, "order-1", "merchant-1", "store-1",
                        new BigDecimal("110000"), new BigDecimal("50000"),
                        "PENDING_DISBURSEMENT", new BigDecimal("60000"))));
        when(store.refund(caseId, "merchant-1", "store-1")).thenReturn(Optional.empty());
        when(store.paidCashForUpdate("order-1", "store-1")).thenReturn(List.of(
                new CashShiftStore.PaidCash(UUID.randomUUID(), new BigDecimal("60000"), allocationId)));
        when(store.refundedForOrder("order-1", "merchant-1", "store-1"))
                .thenReturn(BigDecimal.ZERO);
        MoneyMovement in = new MoneyMovement();
        in.setAccountId(accountId); in.setDirection("IN"); in.setStatus("CONFIRMED");
        in.setAmount(new BigDecimal("60000")); in.setCurrency("VND"); in.setReference("order-1");
        when(movements.findByMerchantIdAndSourceKey("merchant-1",
                "POS_SALE_ALLOCATION:" + allocationId)).thenReturn(Optional.of(in));
        MoneyAccount account = mock(MoneyAccount.class);
        when(account.getMerchantId()).thenReturn("merchant-1");
        when(account.getAccountType()).thenReturn("CASH");
        when(account.getStatus()).thenReturn("ACTIVE");
        when(account.getCurrency()).thenReturn("VND");
        when(account.getStoreId()).thenReturn("store-1");
        when(accounts.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        ZoneId zone = ZoneId.of("Asia/Ho_Chi_Minh");
        var shift = new CashShiftView(shiftId, "merchant-1", "store-1", "owner-1",
                LocalDate.now(zone), "Asia/Ho_Chi_Minh", Instant.now().minusSeconds(3600),
                Instant.now().plusSeconds(3600), "OPEN", 0, List.of(), "hash",
                new BigDecimal("60000"), null, null, null, Instant.now(), null, null);
        when(store.findDate(eq("merchant-1"), eq("store-1"), eq("owner-1"), any()))
                .thenReturn(Optional.of(shift));
        when(store.eligible(eq("merchant-1"), eq("store-1"), eq("owner-1"), any(), any()))
                .thenReturn(List.of(new CashShiftView.Receipt(UUID.randomUUID(), UUID.randomUUID(),
                        "order-1", new BigDecimal("60000"), Instant.now(), "VND")));
        when(store.cashEntries(shiftId)).thenReturn(List.of());
        service = new CashRefundService(orders, approvals, store, funds, actors, merchants);
        service.moneyLinkage(moneyApi, movements, accounts);
    }

    private CashRefundApi.Command command() {
        return new CashRefundApi.Command(caseId, "order-1", "merchant-1", "store-1",
                new BigDecimal("60000"));
    }

    @Test
    void disburseConfirmsExactlyOneOutFromOriginalCashAccount() {
        when(moneyApi.confirm(eq("merchant-1"), eq("membership-1"), any()))
                .thenReturn(new MoneyMovementApi.ConfirmResult(UUID.randomUUID(),
                        "CONFIRMED", BigDecimal.ZERO, new BigDecimal("60000"), false));
        var result = service.disburse(command());
        assertEquals("DISBURSED", result.outcome());
        var captor = ArgumentCaptor.forClass(MoneyMovementApi.ConfirmCommand.class);
        verify(moneyApi, times(1)).confirm(eq("merchant-1"), eq("membership-1"), captor.capture());
        var cmd = captor.getValue();
        assertEquals(accountId, cmd.accountId());
        assertEquals(MoneyMovementApi.Direction.OUT, cmd.direction());
        assertEquals(0, new BigDecimal("60000").compareTo(cmd.amount()));
        assertEquals(MoneyMovementApi.SourceType.REFUND, cmd.sourceType());
        assertEquals("POS_REFUND_CASH:" + caseId, cmd.sourceKey());
        verify(store, times(1)).refund(any(CashShiftView.class),
                any(CashShiftStore.Refund.class), any(UUID.class));
        verify(store, times(1)).cashEntry(any(CashShiftView.class),
                any(CashLedgerEntry.class));
    }

    @Test
    void fundRejectionPropagatesForRollback() {
        when(moneyApi.confirm(anyString(), anyString(), any()))
                .thenThrow(new BusinessException("PHYSICAL_CASH_CANNOT_GO_NEGATIVE",
                        org.springframework.http.HttpStatus.CONFLICT));
        assertThrows(BusinessException.class, () -> service.disburse(command()));
        verify(funds, never()).refresh(any());
    }

    @Test
    void priorRefundWithoutOutNeedsReconciliationNotBackfill() {
        when(store.refund(caseId, "merchant-1", "store-1")).thenReturn(Optional.of(
                new CashShiftStore.Refund(UUID.randomUUID(), caseId, "order-1", "merchant-1",
                        "store-1", shiftId, new BigDecimal("60000"), "VND",
                        "membership-1", Instant.now())));
        when(movements.findByMerchantIdAndSourceKey("merchant-1",
                "POS_REFUND_CASH:" + caseId)).thenReturn(Optional.empty());
        assertThrows(BusinessException.class, () -> service.disburse(command()));
        verify(moneyApi, never()).confirm(anyString(), anyString(), any());
    }

    @Test
    void missingOriginalCashEvidenceBlocksBeforeShiftGuard() {
        when(movements.findByMerchantIdAndSourceKey("merchant-1",
                "POS_SALE_ALLOCATION:" + allocationId)).thenReturn(Optional.empty());
        assertThrows(BusinessException.class, () -> service.disburse(command()));
        verify(store, never()).lock(anyString(), anyString(), anyString());
        verify(moneyApi, never()).confirm(anyString(), anyString(), any());
    }
}
