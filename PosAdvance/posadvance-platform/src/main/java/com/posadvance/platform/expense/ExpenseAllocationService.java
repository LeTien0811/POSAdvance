package com.posadvance.platform.expense;

import com.posadvance.platform.common.exception.BusinessException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * EXP-01..03 (candidate ID, chưa có module trùng): chi phí thực tế/kế hoạch,
 * phân bổ trực tiếp theo Store và chi phí chung theo tỷ trọng doanh thu thuần.
 * Không có cơ sở phân bổ thì để chưa phân bổ; loại trừ COGS để tránh đếm trùng.
 */
public final class ExpenseAllocationService {

    private ExpenseAllocationService() {}

    public enum Kind { ACTUAL, PLANNED }
    public enum Scope { DIRECT, SHARED }

    public record Expense(Kind kind, Scope scope, String storeId, BigDecimal amount, boolean cogs) {}
    public record StoreNetSales(String storeId, BigDecimal netSales) {}
    public record Allocation(Map<String, BigDecimal> byStore, BigDecimal unallocated) {}

    public static Allocation allocate(Expense expense, List<StoreNetSales> stores) {
        if (expense == null || expense.amount() == null || expense.amount().signum() < 0) {
            throw new BusinessException("EXPENSE_AMOUNT_INVALID: Số tiền chi phí không hợp lệ");
        }
        if (expense.cogs()) {
            throw new BusinessException("EXPENSE_COGS_DOUBLE_COUNT: COGS đã ghi nhận qua kho/giá vốn, không phân bổ lại như chi phí");
        }
        if (expense.scope() == Scope.DIRECT) {
            if (expense.storeId() == null || expense.storeId().isBlank()) {
                throw new BusinessException("EXPENSE_DIRECT_STORE_REQUIRED: Chi phí trực tiếp phải gắn Store");
            }
            return new Allocation(Map.of(expense.storeId(), expense.amount()), BigDecimal.ZERO);
        }
        BigDecimal totalNetSales = BigDecimal.ZERO;
        if (stores != null) {
            for (StoreNetSales store : stores) {
                if (store.netSales() != null && store.netSales().signum() > 0) {
                    totalNetSales = totalNetSales.add(store.netSales());
                }
            }
        }
        if (totalNetSales.signum() == 0) {
            return new Allocation(Map.of(), expense.amount());
        }
        Map<String, BigDecimal> byStore = new LinkedHashMap<>();
        BigDecimal allocated = BigDecimal.ZERO;
        String lastStore = null;
        for (StoreNetSales store : stores) {
            if (store.netSales() == null || store.netSales().signum() <= 0) continue;
            BigDecimal share = expense.amount().multiply(store.netSales())
                    .divide(totalNetSales, 2, RoundingMode.HALF_UP);
            byStore.put(store.storeId(), share);
            allocated = allocated.add(share);
            lastStore = store.storeId();
        }
        // Phần dư làm tròn dồn vào Store cuối để tổng phân bổ khớp số tiền gốc.
        BigDecimal residual = expense.amount().subtract(allocated);
        if (residual.signum() != 0 && lastStore != null) {
            byStore.merge(lastStore, residual, BigDecimal::add);
        }
        return new Allocation(Map.copyOf(byStore), BigDecimal.ZERO);
    }
}
