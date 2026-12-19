package com.posadvance.platform.order.internal.entity;

import com.posadvance.platform.inventory.internal.inventory.entity.InventoryMovement;
import com.posadvance.platform.inventory.internal.stock.entity.StockIssueItem;
import com.posadvance.platform.inventory.internal.stock.entity.StockReceiptItem;
import com.posadvance.platform.inventory.internal.stock.entity.StockTakeAdjustmentItem;
import com.posadvance.platform.inventory.internal.stock.entity.StockTransferItem;
import com.posadvance.platform.order.internal.dto.response.OrderPaymentAllocationResponse;
import com.posadvance.platform.order.internal.enums.PaymentMethod;
import jakarta.persistence.Column;
import jakarta.persistence.Table;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Khoa mapping entity <-> cot V5_149 (6A-1b). Chi kiem tra annotation,
 * khong can DB; PgTest migration chay o cong Owner tren DB QA.
 */
class SnapshotMapping6A1bTest {

    private static Column column(Class<?> type, String field) throws Exception {
        Field f = type.getDeclaredField(field);
        Column c = f.getAnnotation(Column.class);
        assertNotNull(c, type.getSimpleName() + "." + field + " thieu @Column");
        return c;
    }

    private static void assertUnitSnapshot(Class<?> type, boolean withBaseQuantity, boolean withLot)
            throws Exception {
        assertEquals("unit_code", column(type, "unitCode").name());
        assertEquals(32, column(type, "unitCode").length());
        Column rate = column(type, "conversionRate");
        assertEquals("conversion_rate", rate.name());
        assertEquals(19, rate.precision());
        assertEquals(6, rate.scale());
        assertEquals("base_unit_code", column(type, "baseUnitCode").name());
        if (withBaseQuantity) {
            Column base = column(type, "baseQuantity");
            assertEquals("base_quantity", base.name());
            assertEquals(19, base.precision());
            assertEquals(4, base.scale());
        }
        if (withLot) {
            assertEquals("lot_id", column(type, "lotId").name());
            assertEquals(255, column(type, "lotId").length());
        }
    }

    @Test
    void unitSnapshotColumnsMatchV5149() throws Exception {
        assertUnitSnapshot(Class.forName(
                "com.posadvance.platform.order.internal.cart.OrderCartLine"), true, false);
        Class<?> hold = Class.forName(
                "com.posadvance.platform.inventory.internal.reservation.InventoryHoldLine");
        assertUnitSnapshot(hold, true, false);
        assertEquals("transaction_quantity", column(hold, "transactionQuantity").name());
        assertUnitSnapshot(InventoryMovement.class, false, true);
        assertEquals("transaction_quantity",
                column(InventoryMovement.class, "transactionQuantity").name());
        assertUnitSnapshot(StockReceiptItem.class, true, true);
        assertUnitSnapshot(StockTransferItem.class, true, true);
        assertUnitSnapshot(StockIssueItem.class, true, true);
        assertUnitSnapshot(StockTakeAdjustmentItem.class, false, true);
    }

    @Test
    void vatSnapshotColumnsMatchV5149() throws Exception {
        assertEquals("vat_classification_code",
                column(OrderItem.class, "vatClassificationCode").name());
        Column treatment = column(OrderItem.class, "vatTaxTreatment");
        assertEquals("vat_tax_treatment", treatment.name());
        assertEquals(16, treatment.length());
        Column percent = column(OrderItem.class, "vatRatePercent");
        assertEquals("vat_rate_percent", percent.name());
        assertEquals(5, percent.precision());
        assertEquals(2, percent.scale());
        assertEquals("vat_einvoice_tax_code",
                column(OrderItem.class, "vatEinvoiceTaxCode").name());
    }

    @Test
    void paymentAllocationMappingAndDto() throws Exception {
        Table table = OrderPaymentAllocation.class.getAnnotation(Table.class);
        assertEquals("order_payment_allocations", table.name());
        assertEquals("order_schema", table.schema());
        for (Map.Entry<String, String> e : Map.of(
                "merchantId", "merchant_id",
                "storeId", "store_id",
                "paymentMethod", "payment_method",
                "amount", "amount",
                "sequenceNo", "sequence_no",
                "reference", "reference",
                "createdAt", "created_at").entrySet()) {
            assertEquals(e.getValue(), column(OrderPaymentAllocation.class, e.getKey()).name());
        }
        OrderPaymentAllocation allocation = OrderPaymentAllocation.builder()
                .id(UUID.randomUUID())
                .merchantId("m1").storeId("s1")
                .paymentMethod(PaymentMethod.MANUAL_TRANSFER)
                .amount(new BigDecimal("150000")).sequenceNo(2)
                .build();
        OrderPaymentAllocationResponse dto = OrderPaymentAllocationResponse.from(allocation);
        assertEquals("MANUAL_TRANSFER", dto.paymentMethod());
        assertEquals(0, dto.amount().compareTo(new BigDecimal("150000")));
        assertEquals(2, dto.sequenceNo());
        assertNull(dto.reference());
    }
}
