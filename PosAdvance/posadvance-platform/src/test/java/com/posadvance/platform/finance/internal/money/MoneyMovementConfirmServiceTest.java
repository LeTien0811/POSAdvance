package com.posadvance.platform.finance.internal.money;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.posadvance.platform.finance.api.MoneyMovementApi;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Kiểm tra lệnh tiền qua repository mock, không kiểm tra khóa PostgreSQL. */
class MoneyMovementConfirmServiceTest {
    private final Map<UUID, MoneyAccount> accountStore = new ConcurrentHashMap<>();
    private final Map<String, MoneyMovement> movementStore = new ConcurrentHashMap<>();
    private final Map<UUID, Obligation> obligationStore = new ConcurrentHashMap<>();
    private final Map<String, ReconcileItem> manualReconcileStore = new ConcurrentHashMap<>();
    private final List<ReconcileItem> reconcileStore = Collections.synchronizedList(new ArrayList<>());
    private MoneyMovementConfirmService service;
    private MoneyAccount bank;
    private MoneyAccount cash;

    @BeforeEach
    void setUp() {
        MoneyAccountRepository accounts = mock(MoneyAccountRepository.class);
        when(accounts.findByIdForUpdate(any())).thenAnswer(inv ->
                Optional.ofNullable(accountStore.get(inv.getArgument(0))));
        when(accounts.save(any())).thenAnswer(inv -> inv.getArgument(0));
        MoneyMovementRepository movements = mock(MoneyMovementRepository.class);
        when(movements.findByMerchantIdAndSourceKey(anyString(), anyString())).thenAnswer(inv ->
                Optional.ofNullable(movementStore.get(inv.getArgument(0) + "|" + inv.getArgument(1))));
        when(movements.findAccountIdByMerchantIdAndSourceKey(anyString(), anyString())).thenAnswer(inv ->
                Optional.ofNullable(movementStore.get(inv.getArgument(0) + "|" + inv.getArgument(1)))
                        .map(MoneyMovement::getAccountId));
        when(movements.save(any())).thenAnswer(inv -> {
            MoneyMovement m = inv.getArgument(0);
            if (m.getId() == null) {
                var field = MoneyMovement.class.getDeclaredField("id");
                field.setAccessible(true);
                field.set(m, UUID.randomUUID());
            }
            movementStore.put(m.getMerchantId() + "|" + m.getSourceKey(), m);
            return m;
        });
        ObligationRepository obligations = mock(ObligationRepository.class);
        when(obligations.findByIdForUpdate(any())).thenAnswer(inv ->
                Optional.ofNullable(obligationStore.get(inv.getArgument(0))));
        when(obligations.save(any())).thenAnswer(inv -> inv.getArgument(0));
        SettlementAllocationRepository allocations = mock(SettlementAllocationRepository.class);
        when(allocations.findByObligationIdAndMovementId(any(), any())).thenReturn(Optional.empty());
        when(allocations.save(any())).thenAnswer(inv -> inv.getArgument(0));
        ReconcileItemRepository reconcile = mock(ReconcileItemRepository.class);
        when(reconcile.findByMerchantIdAndManualSourceKey(anyString(), anyString())).thenAnswer(inv ->
                Optional.ofNullable(manualReconcileStore.get(inv.getArgument(0) + "|" + inv.getArgument(1))));
        when(reconcile.save(any())).thenAnswer(inv -> {
            ReconcileItem item = inv.getArgument(0);
            reconcileStore.add(item);
            if (item.getManualSourceKey() != null) {
                manualReconcileStore.put(item.getMerchantId() + "|" + item.getManualSourceKey(), item);
            }
            return inv.getArgument(0);
        });
        service = new MoneyMovementConfirmService(accounts, movements, obligations, allocations, reconcile);
        bank = account("BANK", "1000000");
        cash = account("CASH", "500000");
    }

    private MoneyAccount account(String type, String balance) {
        MoneyAccount a = new MoneyAccount();
        a.setMerchantId("m1");
        a.setAccountType(type);
        a.setName(type);
        a.setCurrency("VND");
        a.setStatus("ACTIVE");
        a.setBalance(new BigDecimal(balance));
        // Gán id qua reflection vì entity dùng @GeneratedValue.
        try {
            var f = MoneyAccount.class.getDeclaredField("id");
            f.setAccessible(true);
            f.set(a, UUID.randomUUID());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        accountStore.put(a.getId(), a);
        return a;
    }

    private MoneyMovementApi.ConfirmCommand cmd(MoneyAccount a, MoneyMovementApi.SourceType source,
                                                String key, String amount) {
        return new MoneyMovementApi.ConfirmCommand(a.getId(), MoneyMovementApi.Direction.IN,
                new BigDecimal(amount), "VND", source, key, "ORDER-1", null, null);
    }

    @Test
    void manualThenCassoWithDifferentSourceKeysBooksOnlyVerifiedMovement() {
        bank.setProvider("CASSO");
        var manual = cmd(bank, MoneyMovementApi.SourceType.MANUAL, "receipt-1", "200000");
        var first = service.confirm("m1", "member1", manual);
        assertEquals("RECONCILIATION_REQUIRED", first.status());
        assertNull(first.movementId());
        assertTrue(service.confirm("m1", "member1", manual).duplicate());
        assertEquals(1, reconcileStore.size());
        service.confirm("m1", null, cmd(bank, MoneyMovementApi.SourceType.CASSO, "provider-1", "200000"));
        assertEquals(1, movementStore.size());
        assertEquals(new BigDecimal("1200000"), bank.getBalance());
    }

    @Test
    void cassoThenManualWithDifferentSourceKeysKeepsManualEvidenceForReview() {
        bank.setProvider("CASSO");
        service.confirm("m1", null, cmd(bank, MoneyMovementApi.SourceType.CASSO, "provider-2", "200000"));
        var second = service.confirm("m1", "member1", cmd(bank, MoneyMovementApi.SourceType.MANUAL,
                "receipt-2", "200000"));
        assertEquals("RECONCILIATION_REQUIRED", second.status());
        assertEquals(1, movementStore.size());
        assertEquals(1, reconcileStore.size());
    }

    @Test
    void sourceKeyCannotBeReallocatedToOtherObligation() {
        service.confirm("m1", "member1", cmd(bank, MoneyMovementApi.SourceType.MANUAL, "receipt-3", "1000"));
        var conflictCommand = new MoneyMovementApi.ConfirmCommand(bank.getId(), MoneyMovementApi.Direction.IN,
                new BigDecimal("1000"), "VND", MoneyMovementApi.SourceType.MANUAL, "receipt-3",
                "ORDER-1", UUID.randomUUID(), null);
        var result = service.confirm("m1", "member1", conflictCommand);
        assertEquals("RECONCILIATION_REQUIRED", result.status());
        assertEquals(BigDecimal.ZERO, result.allocatedAmount());
        assertEquals(1, movementStore.size());
    }

    @Test
    void repeatedCallbackWithDifferentAmountOpensReconcile() {
        service.confirm("m1", null, cmd(bank, MoneyMovementApi.SourceType.CASSO, "tx-9", "200000"));
        service.confirm("m1", null, cmd(bank, MoneyMovementApi.SourceType.CASSO, "tx-9", "250000"));
        assertEquals(1, movementStore.size());
        assertEquals("SOURCE_KEY_FACT_MISMATCH", reconcileStore.get(0).getReason());
    }

    @Test
    void physicalCashCannotGoNegative() {
        var out = new MoneyMovementApi.ConfirmCommand(cash.getId(), MoneyMovementApi.Direction.OUT,
                new BigDecimal("600000"), "VND", MoneyMovementApi.SourceType.MANUAL, "out-1", null, null, null);
        assertThrows(RuntimeException.class, () -> service.confirm("m1", "member1", out));
        assertEquals(new BigDecimal("500000"), cash.getBalance());
    }

    @Test
    void overpaymentAllocatesBoundedAndKeepsExcessForReconcile() throws Exception {
        Obligation obligation = new Obligation();
        obligation.setMerchantId("m1");
        obligation.setCurrency("VND");
        obligation.setTotalAmount(new BigDecimal("300000"));
        obligation.setSettledAmount(BigDecimal.ZERO);
        obligation.setStatus("OPEN");
        var f = Obligation.class.getDeclaredField("id");
        f.setAccessible(true);
        f.set(obligation, UUID.randomUUID());
        obligationStore.put(obligation.getId(), obligation);
        var command = new MoneyMovementApi.ConfirmCommand(bank.getId(), MoneyMovementApi.Direction.IN,
                new BigDecimal("500000"), "VND", MoneyMovementApi.SourceType.CASSO, "tx-over",
                "ORDER-2", obligation.getId(), null);
        var result = service.confirm("m1", null, command);
        assertEquals(new BigDecimal("300000"), result.allocatedAmount());
        assertEquals(new BigDecimal("200000"), result.excessAmount());
        assertEquals("SETTLED", obligation.getStatus());
        assertEquals("OVERPAYMENT_OR_SECOND_TRANSFER", reconcileStore.get(0).getReason());
    }

    @Test
    void transferHasLinkedLegsFeeAndPendingReceipt() {
        service.transfer("m1", "member1", bank.getId(), cash.getId(),
                new BigDecimal("100000"), new BigDecimal("10000"), "VND", "tr-1");
        assertEquals(new BigDecimal("890000"), bank.getBalance());
        assertEquals(new BigDecimal("500000"), cash.getBalance(), "chân đến chưa cộng khi còn in-transit");
        service.confirmTransferReceipt("m1", "member1", "tr-1");
        var again = service.confirmTransferReceipt("m1", "member1", "tr-1");
        assertTrue(again.duplicate());
        assertEquals(new BigDecimal("600000"), cash.getBalance());
    }

    @Test
    void crossTenantAccountIsDenied() {
        assertThrows(RuntimeException.class,
                () -> service.confirm("m2", "member9", cmd(bank, MoneyMovementApi.SourceType.MANUAL, "x-1", "1000")));
    }
}
