package com.posadvance.platform.inventory.internal.inventory.repository;
import java.math.BigDecimal;
/** Shared aggregate outflow boundary. Existing consumers retain the exact method signature. */
public interface ReservedStockWriter {
    int atomicDeductStock(String balanceId,BigDecimal quantity);
}
