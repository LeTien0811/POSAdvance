package com.posadvance.platform.finance.internal.debt;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.posadvance.platform.customer.api.CustomerApi;
import com.posadvance.platform.finance.api.CustomerDebtApi;
import com.posadvance.platform.finance.api.MoneyMovementApi;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/**
 * Legacy repayment chưa allocation: remaining theo allocation bị thổi
 * phồng so với balance thật, nên thu/điều chỉnh mới phải bị chặn trước
 * khi chạm tiền cho tới khi đối soát thủ công entry legacy.
 */
class CustomerDebtLegacyGuardTest {

    private CustomerDebtService serviceWithLegacy(JdbcTemplate jdbc, MoneyMovementApi money) {
        CustomerApi customers = mock(CustomerApi.class);
        when(customers.existsForMerchant(anyString(), any())).thenReturn(true);
        when(jdbc.queryForObject(anyString(), eq(Object.class), any())).thenReturn(null);
        when(jdbc.query(anyString(), any(RowMapper.class), any(), any()))
                .thenReturn(List.of());
        when(jdbc.queryForObject(anyString(), eq(BigDecimal.class),
                any(), any(), any(), any()))
                .thenReturn(new BigDecimal("50000"));
        return new CustomerDebtService(jdbc, money, customers);
    }

    @Test
    void repayBlockedBeforeMoneyMovementWhenLegacyUnallocated() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        MoneyMovementApi money = mock(MoneyMovementApi.class);
        var service = serviceWithLegacy(jdbc, money);
        var ex = assertThrows(IllegalStateException.class, () -> service.repay(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("100000"), "key-1", null,
                List.of(new CustomerDebtApi.Allocation(
                        UUID.randomUUID(), new BigDecimal("100000")))));
        assertTrue(ex.getMessage().startsWith(
                "LEGACY_DEBT_REPAYMENT_UNALLOCATED_RECONCILIATION_REQUIRED"));
        verify(money, never()).confirm(anyString(), any(), any());
    }

    @Test
    void returnAdjustmentBlockedWhenLegacyUnallocated() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        MoneyMovementApi money = mock(MoneyMovementApi.class);
        var service = serviceWithLegacy(jdbc, money);
        var ex = assertThrows(IllegalStateException.class, () -> service.adjustForReturn(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("100000")));
        assertTrue(ex.getMessage().startsWith(
                "LEGACY_DEBT_REPAYMENT_UNALLOCATED_RECONCILIATION_REQUIRED"));
    }
}
