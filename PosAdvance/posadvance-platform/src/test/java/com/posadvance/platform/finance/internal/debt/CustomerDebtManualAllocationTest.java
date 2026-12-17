package com.posadvance.platform.finance.internal.debt;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.posadvance.platform.finance.api.CustomerDebtApi.Allocation;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** BCR-02: phân bổ thủ công — không FIFO/mặc định, tổng phải khớp số thu. */
class CustomerDebtManualAllocationTest {
    private final UUID charge1 = UUID.randomUUID();
    private final UUID charge2 = UUID.randomUUID();

    @Test
    void partialAndMultipleManualAllocationsAccepted() {
        assertDoesNotThrow(() -> CustomerDebtService.validateAllocations(
                new BigDecimal("70"), List.of(
                        new Allocation(charge1, new BigDecimal("40")),
                        new Allocation(charge2, new BigDecimal("30")))));
    }

    @Test
    void missingAllocationsRejectedNoFifoDefault() {
        assertThrows(IllegalArgumentException.class, () ->
                CustomerDebtService.validateAllocations(new BigDecimal("70"), List.of()));
        assertThrows(IllegalArgumentException.class, () ->
                CustomerDebtService.validateAllocations(new BigDecimal("70"), null));
    }

    @Test
    void mismatchedTotalRejectedNoAdvanceOrRedistribution() {
        assertThrows(IllegalArgumentException.class, () ->
                CustomerDebtService.validateAllocations(new BigDecimal("100"),
                        List.of(new Allocation(charge1, new BigDecimal("70")))));
        assertThrows(IllegalArgumentException.class, () ->
                CustomerDebtService.validateAllocations(new BigDecimal("50"),
                        List.of(new Allocation(charge1, new BigDecimal("70")))));
    }

    @Test
    void duplicateAndNonPositiveAllocationsRejected() {
        assertThrows(IllegalArgumentException.class, () ->
                CustomerDebtService.validateAllocations(new BigDecimal("70"), List.of(
                        new Allocation(charge1, new BigDecimal("40")),
                        new Allocation(charge1, new BigDecimal("30")))));
        assertThrows(IllegalArgumentException.class, () ->
                CustomerDebtService.validateAllocations(new BigDecimal("70"),
                        List.of(new Allocation(charge1, BigDecimal.ZERO))));
    }
}
