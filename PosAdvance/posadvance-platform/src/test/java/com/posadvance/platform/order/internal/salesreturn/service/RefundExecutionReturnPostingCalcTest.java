package com.posadvance.platform.order.internal.salesreturn.service;

import com.posadvance.platform.order.internal.entity.OrderItem;
import com.posadvance.platform.order.internal.salesreturn.entity.ReturnCase;
import com.posadvance.platform.order.internal.salesreturn.entity.ReturnCaseItem;
import com.posadvance.platform.order.internal.salesreturn.enums.ReturnDisposition;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** BCR-03: VAT snapshot từng dòng, duyệt từng phần, COGS chỉ RESTOCK. NOT_RUN. */
class RefundExecutionReturnPostingCalcTest {

    @Test
    void partialApproveMixedVatAndRestockOnlyCogs() {
        UUID o1 = UUID.randomUUID(), o2 = UUID.randomUUID();
        OrderItem a = OrderItem.builder().id(o1).quantity(new BigDecimal("2"))
                .vatAmount(new BigDecimal("20")).build();
        OrderItem b = OrderItem.builder().id(o2).quantity(new BigDecimal("1"))
                .vatAmount(BigDecimal.ZERO).build();
        ReturnCaseItem i1 = ReturnCaseItem.builder().id(UUID.randomUUID()).orderItemId(o1)
                .requestedQty(new BigDecimal("1")).receivedQty(new BigDecimal("1"))
                .lineTotal(new BigDecimal("110")).unitCost(new BigDecimal("30"))
                .disposition(ReturnDisposition.RESTOCK).build();
        ReturnCaseItem i2 = ReturnCaseItem.builder().id(UUID.randomUUID()).orderItemId(o2)
                .requestedQty(new BigDecimal("1")).receivedQty(new BigDecimal("1"))
                .lineTotal(new BigDecimal("90")).unitCost(new BigDecimal("40"))
                .disposition(ReturnDisposition.DISPOSAL).build();
        ReturnCase c = ReturnCase.builder().items(List.of(i1, i2)).build();
        // Duyệt 100/200: dòng1 nhận 55, VAT dòng1 = 10 * 55/110 = 5; dòng2 VAT 0.
        var calc = RefundExecutionService.calculateReturnPosting(c, new BigDecimal("100"), List.of(a, b));
        assertEquals(0, new BigDecimal("5.0000").compareTo(calc.vatAmount()));
        // Chỉ RESTOCK hoàn COGS 1*30, DISPOSAL không hoàn.
        assertEquals(0, new BigDecimal("30.0000").compareTo(calc.cogsReversal()));
    }
}
