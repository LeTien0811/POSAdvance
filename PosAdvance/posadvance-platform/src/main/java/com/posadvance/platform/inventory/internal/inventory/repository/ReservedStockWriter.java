package com.posadvance.platform.inventory.internal.inventory.repository;
import java.math.BigDecimal;
/** Shared aggregate outflow boundary. Existing consumers retain the exact method signature. */
public interface ReservedStockWriter {
    int atomicDeductStock(String balanceId,BigDecimal quantity);
    /** Tong ton dang giu HELD chua tat toan; am = du lieu lech, caller fail-closed. */
    BigDecimal activeReservedQuantity(String merchantId,String storeId,String productId);
}
