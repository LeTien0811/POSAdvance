package com.posadvance.platform.order.internal.domain;
import static org.junit.jupiter.api.Assertions.*;
import com.posadvance.platform.common.exception.BusinessException;
import java.math.BigDecimal; import java.util.List;
import org.junit.jupiter.api.Test;
/** DEC-08/10 (NOT_RUN): tách trạng thái, tie promotion fail, cancel vs return. */
class OrderDec10Test {
    @Test void paymentAndDebtFromEvidence(){
        assertEquals(OrderStateSeparation.PaymentState.PARTIALLY_PAID,
            OrderStateSeparation.paymentState(new BigDecimal("100"),new BigDecimal("40"),BigDecimal.ZERO));
        assertEquals(OrderStateSeparation.PaymentState.PARTIALLY_REFUNDED,
            OrderStateSeparation.paymentState(new BigDecimal("100"),new BigDecimal("100"),new BigDecimal("30")));
        assertEquals(OrderStateSeparation.DebtState.PARTIALLY_SETTLED,
            OrderStateSeparation.debtState(new BigDecimal("100"),new BigDecimal("40")));
        assertTrue(OrderStateSeparation.canCancelUnfulfilled(OrderStateSeparation.FulfillmentState.RESERVED));
        assertFalse(OrderStateSeparation.canCancelUnfulfilled(OrderStateSeparation.FulfillmentState.FULFILLED));
        assertTrue(OrderStateSeparation.canReturnFulfilled(OrderStateSeparation.FulfillmentState.FULFILLED));
    }
    @Test void promotionTieFails(){
        var tied=List.of(new PromotionTieSelection.Candidate("p1",1,new BigDecimal("90")),
                         new PromotionTieSelection.Candidate("p2",1,new BigDecimal("90")));
        assertThrows(BusinessException.class,()->PromotionTieSelection.selectBestPrice(tied));
        var clear=List.of(new PromotionTieSelection.Candidate("p1",2,new BigDecimal("90")),
                          new PromotionTieSelection.Candidate("p2",1,new BigDecimal("90")));
        assertEquals("p2",PromotionTieSelection.selectBestPrice(clear).promotionId());
    }
}
