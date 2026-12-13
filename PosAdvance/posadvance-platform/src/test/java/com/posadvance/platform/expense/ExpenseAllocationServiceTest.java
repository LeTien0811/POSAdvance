package com.posadvance.platform.expense;

import com.posadvance.platform.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

/** EXP allocation tests (source only, NOT_RUN). */
class ExpenseAllocationServiceTest {
    @Test void sharedByNetSalesSumsToAmount() {
        var result = ExpenseAllocationService.allocate(
            new ExpenseAllocationService.Expense(ExpenseAllocationService.Kind.ACTUAL,
                ExpenseAllocationService.Scope.SHARED, null, new BigDecimal("100"), false),
            List.of(new ExpenseAllocationService.StoreNetSales("S1", new BigDecimal("300")),
                    new ExpenseAllocationService.StoreNetSales("S2", new BigDecimal("100"))));
        assertEquals(0, new BigDecimal("75.00").compareTo(result.byStore().get("S1")));
        assertEquals(0, BigDecimal.ZERO.compareTo(result.unallocated()));
    }
    @Test void noBasisUnallocatedAndCogsRejected() {
        var result = ExpenseAllocationService.allocate(
            new ExpenseAllocationService.Expense(ExpenseAllocationService.Kind.PLANNED,
                ExpenseAllocationService.Scope.SHARED, null, new BigDecimal("50"), false), List.of());
        assertEquals(0, new BigDecimal("50").compareTo(result.unallocated()));
        assertThrows(BusinessException.class, () -> ExpenseAllocationService.allocate(
            new ExpenseAllocationService.Expense(ExpenseAllocationService.Kind.ACTUAL,
                ExpenseAllocationService.Scope.DIRECT, "S1", new BigDecimal("10"), true), List.of()));
    }
}
