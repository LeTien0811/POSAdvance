package com.posadvance.platform.finance.internal;

import com.posadvance.platform.finance.api.MoneyMovementApi;
import com.posadvance.platform.finance.api.event.PaymentCompletedEvent;
import com.posadvance.platform.finance.api.query.PaymentAllocationSnapshot;
import com.posadvance.platform.finance.api.query.PaymentOrderLookup;
import com.posadvance.platform.finance.api.query.PaymentOrderSnapshot;
import com.posadvance.platform.finance.internal.entity.PaymentTransaction;
import com.posadvance.platform.finance.internal.money.MoneyAccount;
import com.posadvance.platform.finance.internal.money.MoneyAccountRepository;
import com.posadvance.platform.finance.internal.repository.PaymentTransactionRepository;
import com.posadvance.platform.finance.internal.service.PaymentService;
import com.posadvance.platform.finance.internal.shift.CashShiftProperties;
import com.posadvance.platform.finance.internal.shift.CashShiftStore;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Tiền thực thu checkout giỏ đã chốt: ghi từng phần, chống trùng theo phân bổ,
 * không phát sự kiện thu hết đơn cho đơn kết hợp tiền mặt + nợ. */
class CheckoutCollectedPaymentTest {
    private static final String ORDER = UUID.randomUUID().toString();
    private static final String ALLOCATION = UUID.randomUUID().toString();
    private static final String MERCHANT = "merchant-1";
    private static final String STORE = "store-1";
    private static final String ACTOR = "membership-1";

    private PaymentTransactionRepository transactions;
    private PaymentOrderLookup orders;
    private MoneyAccountRepository accounts;
    private MoneyMovementApi movements;
    private CashShiftStore shifts;
    private ApplicationEventPublisher publisher;
    private PaymentServiceImpl service;

    @BeforeEach
    void setUp() {
        transactions = mock(PaymentTransactionRepository.class);
        orders = mock(PaymentOrderLookup.class);
        accounts = mock(MoneyAccountRepository.class);
        movements = mock(MoneyMovementApi.class);
        shifts = mock(CashShiftStore.class);
        publisher = mock(ApplicationEventPublisher.class);
        service = new PaymentServiceImpl(mock(PaymentService.class), transactions, publisher, orders);
        service.moneyAccountLinkage(accounts, movements);
        CashShiftProperties properties = new CashShiftProperties();
        properties.setEnabled(true);
        MerchantQueryApi merchants = mock(MerchantQueryApi.class);
        when(merchants.findStoreTimeZone(MERCHANT, STORE)).thenReturn(Optional.of("Asia/Ho_Chi_Minh"));
        service.cashReceiptLinkage(shifts, properties, merchants);

        when(orders.lockForPayment(ORDER, STORE)).thenReturn(Optional.of(new PaymentOrderSnapshot(
                ORDER, MERCHANT, STORE, new BigDecimal("110000"), "COMPLETED", Instant.now(),
                "POS-1", "CASH", null, "cashier-1", "VND")));
        MoneyAccount cash = mock(MoneyAccount.class);
        when(cash.getId()).thenReturn(UUID.randomUUID());
        when(cash.getStoreId()).thenReturn(STORE);
        when(cash.getAccountType()).thenReturn("CASH");
        when(cash.getStatus()).thenReturn("ACTIVE");
        when(cash.getCurrency()).thenReturn("VND");
        when(accounts.findByMerchantIdOrderByNameAsc(MERCHANT)).thenReturn(List.of(cash));
        when(movements.confirm(eq(MERCHANT), any(), any())).thenReturn(new MoneyMovementApi.ConfirmResult(
                UUID.randomUUID(), "CONFIRMED", new BigDecimal("60000"), BigDecimal.ZERO, false));
        when(transactions.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        // Dòng phân bổ đã lưu: tiền mặt 60.000 của đơn 110.000 (phần còn lại nợ).
        when(orders.findAllocationForPayment(ALLOCATION, ORDER, STORE)).thenReturn(Optional.of(
                new PaymentAllocationSnapshot(ALLOCATION, ORDER, MERCHANT, STORE, "CASH",
                        new BigDecimal("60000"))));
    }

    @Test
    void partialCashOfCombinedOrderRecordsOnlyCollectedPartWithoutPaidEvent() {
        when(transactions.findByOrderIdIn(List.of(ORDER))).thenReturn(List.of());

        service.recordCheckoutCollectedPayment(ALLOCATION, ORDER, MERCHANT, STORE,
                new BigDecimal("60000"), "CASH", ACTOR);

        ArgumentCaptor<PaymentTransaction> saved = ArgumentCaptor.forClass(PaymentTransaction.class);
        verify(transactions).saveAndFlush(saved.capture());
        assertEquals(new BigDecimal("60000"), saved.getValue().getAmount());
        assertEquals("CASH", saved.getValue().getPaymentMethod());
        assertEquals("SUCCESS", saved.getValue().getStatus());
        assertEquals(UUID.fromString(ALLOCATION), saved.getValue().getAllocationId());
        ArgumentCaptor<MoneyMovementApi.ConfirmCommand> command =
                ArgumentCaptor.forClass(MoneyMovementApi.ConfirmCommand.class);
        verify(movements).confirm(eq(MERCHANT), eq(ACTOR), command.capture());
        assertEquals("POS_SALE_ALLOCATION:" + ALLOCATION, command.getValue().sourceKey());
        assertEquals(new BigDecimal("60000"), command.getValue().amount());
        verify(shifts).lock(MERCHANT, STORE, "cashier-1");
        verify(shifts).capture(any(), eq(ORDER), eq(MERCHANT), eq(STORE), eq("cashier-1"),
                eq(new BigDecimal("60000")), any(), eq("VND"), eq(null));
        verify(publisher, never()).publishEvent(any(PaymentCompletedEvent.class));
    }

    @Test
    void replaySameAllocationDoesNotCreateSecondTransaction() {
        PaymentTransaction existing = PaymentTransaction.builder()
                .id(UUID.randomUUID()).storeId(STORE).orderId(ORDER)
                .allocationId(UUID.fromString(ALLOCATION))
                .amount(new BigDecimal("60000")).paymentMethod("CASH").status("SUCCESS").build();
        when(transactions.findByAllocationId(UUID.fromString(ALLOCATION)))
                .thenReturn(Optional.of(existing));
        when(transactions.findByOrderIdIn(List.of(ORDER))).thenReturn(List.of(existing));
        when(transactions.findCurrentStatusById(existing.getId())).thenReturn(Optional.of("SUCCESS"));

        service.recordCheckoutCollectedPayment(ALLOCATION, ORDER, MERCHANT, STORE,
                new BigDecimal("60000"), "CASH", ACTOR);

        verify(transactions, never()).saveAndFlush(any());
        verify(publisher, never()).publishEvent(any(PaymentCompletedEvent.class));
    }

    @Test
    void sameMethodAmountFromAnotherSourceIsConflictAndDoesNotCreditFund() {
        PaymentTransaction foreign = PaymentTransaction.builder()
                .id(UUID.randomUUID()).storeId(STORE).orderId(ORDER)
                .amount(new BigDecimal("60000")).paymentMethod("CASH").status("SUCCESS").build();
        when(transactions.findByAllocationId(UUID.fromString(ALLOCATION)))
                .thenReturn(Optional.empty());
        when(transactions.findByOrderIdIn(List.of(ORDER))).thenReturn(List.of(foreign));
        when(transactions.findCurrentStatusById(foreign.getId())).thenReturn(Optional.of("SUCCESS"));

        assertThrows(IllegalStateException.class, () -> service.recordCheckoutCollectedPayment(
                ALLOCATION, ORDER, MERCHANT, STORE, new BigDecimal("60000"), "CASH", ACTOR));

        verify(transactions, never()).saveAndFlush(any());
        verify(movements, never()).confirm(any(), any(), any());
        verify(shifts, never()).capture(any(), any(), any(), any(), any(), any(), any(), any(), any());
        verify(publisher, never()).publishEvent(any(PaymentCompletedEvent.class));
    }

    @Test
    void amountAboveOrderTotalOrDebtMethodIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> service.recordCheckoutCollectedPayment(
                ALLOCATION, ORDER, MERCHANT, STORE, new BigDecimal("110001"), "CASH", ACTOR));
        assertThrows(IllegalArgumentException.class, () -> service.recordCheckoutCollectedPayment(
                ALLOCATION, ORDER, MERCHANT, STORE, new BigDecimal("50000"), "DEBT", ACTOR));
        verify(transactions, never()).saveAndFlush(any());
    }

    @Test
    void financeRejectionPropagatesSoCheckoutRollsBack() {
        when(transactions.findByOrderIdIn(List.of(ORDER))).thenReturn(List.of());
        when(accounts.findByMerchantIdOrderByNameAsc(MERCHANT)).thenReturn(List.of());

        assertThrows(IllegalStateException.class, () -> service.recordCheckoutCollectedPayment(
                ALLOCATION, ORDER, MERCHANT, STORE, new BigDecimal("60000"), "CASH", ACTOR));
        verify(transactions, never()).saveAndFlush(any());
    }

    @Test
    void sameAllocationIdWithDifferentDataIsRejected() {
        // Cùng ID nhưng số tiền/phương thức khác dòng đã lưu: từ chối, không
        // coi là replay và không ghi giao dịch.
        assertThrows(IllegalArgumentException.class, () -> service.recordCheckoutCollectedPayment(
                ALLOCATION, ORDER, MERCHANT, STORE, new BigDecimal("50000"), "CASH", ACTOR));
        assertThrows(IllegalArgumentException.class, () -> service.recordCheckoutCollectedPayment(
                ALLOCATION, ORDER, MERCHANT, STORE, new BigDecimal("60000"), "MANUAL_TRANSFER", ACTOR));
        // Allocation không tồn tại trong phạm vi đơn/Điểm cũng fail-closed.
        String unknown = UUID.randomUUID().toString();
        when(orders.findAllocationForPayment(unknown, ORDER, STORE)).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> service.recordCheckoutCollectedPayment(
                unknown, ORDER, MERCHANT, STORE, new BigDecimal("60000"), "CASH", ACTOR));
        verify(transactions, never()).saveAndFlush(any());
        verify(movements, never()).confirm(any(), any(), any());
    }

    @Test
    void cashPlusTransferRecordsTwoSeparateCollectedParts() {
        String transferAllocation = UUID.randomUUID().toString();
        when(orders.findAllocationForPayment(transferAllocation, ORDER, STORE)).thenReturn(Optional.of(
                new PaymentAllocationSnapshot(transferAllocation, ORDER, MERCHANT, STORE,
                        "MANUAL_TRANSFER", new BigDecimal("50000"))));
        MoneyAccount bank = mock(MoneyAccount.class);
        when(bank.getId()).thenReturn(UUID.randomUUID());
        when(bank.getStoreId()).thenReturn(STORE);
        when(bank.getAccountType()).thenReturn("BANK");
        when(bank.getStatus()).thenReturn("ACTIVE");
        when(bank.getCurrency()).thenReturn("VND");
        MoneyAccount cash = mock(MoneyAccount.class);
        when(cash.getId()).thenReturn(UUID.randomUUID());
        when(cash.getStoreId()).thenReturn(STORE);
        when(cash.getAccountType()).thenReturn("CASH");
        when(cash.getStatus()).thenReturn("ACTIVE");
        when(cash.getCurrency()).thenReturn("VND");
        when(accounts.findByMerchantIdOrderByNameAsc(MERCHANT)).thenReturn(List.of(cash, bank));
        when(transactions.findByOrderIdIn(List.of(ORDER))).thenReturn(List.of());

        service.recordCheckoutCollectedPayment(ALLOCATION, ORDER, MERCHANT, STORE,
                new BigDecimal("60000"), "CASH", ACTOR);
        service.recordCheckoutCollectedPayment(transferAllocation, ORDER, MERCHANT, STORE,
                new BigDecimal("50000"), "MANUAL_TRANSFER", ACTOR);

        ArgumentCaptor<MoneyMovementApi.ConfirmCommand> commands =
                ArgumentCaptor.forClass(MoneyMovementApi.ConfirmCommand.class);
        verify(movements, org.mockito.Mockito.times(2)).confirm(eq(MERCHANT), any(), commands.capture());
        assertEquals(List.of("POS_SALE_ALLOCATION:" + ALLOCATION,
                        "POS_SALE_ALLOCATION:" + transferAllocation),
                commands.getAllValues().stream().map(MoneyMovementApi.ConfirmCommand::sourceKey).toList());
        verify(transactions, org.mockito.Mockito.times(2)).saveAndFlush(any());
        // Chứng cứ ca chỉ cho phần tiền mặt, đúng thu ngân của đơn.
        verify(shifts, org.mockito.Mockito.times(1)).capture(any(), eq(ORDER), eq(MERCHANT),
                eq(STORE), eq("cashier-1"), eq(new BigDecimal("60000")), any(), eq("VND"), eq(null));
        verify(publisher, never()).publishEvent(any(PaymentCompletedEvent.class));
    }

    @Test
    void secondCollectedPartFailurePropagatesForWholeCheckoutRollback() {
        // Phần tiền mặt đã ghi trong transaction checkout; phần chuyển khoản
        // lỗi (không có quỹ ngân hàng) phải ném lỗi ra ngoài. Hàm chạy
        // Propagation.MANDATORY cùng transaction checkout nên lỗi này rollback
        // cả phần thứ nhất, đơn, tồn và nợ (chứng minh thật ở cổng API Fedora).
        String transferAllocation = UUID.randomUUID().toString();
        when(orders.findAllocationForPayment(transferAllocation, ORDER, STORE)).thenReturn(Optional.of(
                new PaymentAllocationSnapshot(transferAllocation, ORDER, MERCHANT, STORE,
                        "MANUAL_TRANSFER", new BigDecimal("50000"))));
        when(transactions.findByOrderIdIn(List.of(ORDER))).thenReturn(List.of());
        service.recordCheckoutCollectedPayment(ALLOCATION, ORDER, MERCHANT, STORE,
                new BigDecimal("60000"), "CASH", ACTOR);
        // setUp chỉ có quỹ tiền mặt: phần chuyển khoản không có quỹ nhận.
        assertThrows(IllegalStateException.class, () -> service.recordCheckoutCollectedPayment(
                transferAllocation, ORDER, MERCHANT, STORE, new BigDecimal("50000"),
                "MANUAL_TRANSFER", ACTOR));
    }
}
