package com.posadvance.platform.finance.internal.service;

import com.posadvance.platform.finance.api.query.PaymentAllocationSnapshot;
import com.posadvance.platform.finance.api.query.PaymentOrderSnapshot;
import com.posadvance.platform.finance.internal.entity.PaymentTransaction;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class SettlementEvidenceServiceTest {
    private final UUID cash=UUID.randomUUID(), debt=UUID.randomUUID();
    private final String merchant="test-merchant", store="test-store", orderId=UUID.randomUUID().toString();
    private final PaymentOrderSnapshot order=new PaymentOrderSnapshot(orderId,merchant,store,money("110000"),
            "COMPLETED",Instant.parse("2026-12-20T02:00:00Z"),"POS-1","CASH",null,null,"VND");
    private final List<PaymentAllocationSnapshot> split=List.of(
            leg(cash,merchant,store,"CASH","60000"),leg(debt,merchant,store,"DEBT","50000"));

    @Test void cash60kPlusDebt50kUsesOwnAllocation() {
        var r=SettlementEvidenceService.compare(payment(cash,"CASH","SUCCESS","60000"),order,split);
        assertEquals("MATCHED_PAYMENT_ORDER",r.status()); assertEquals("CHECKOUT_ALLOCATION",r.basis());
        assertEquals(money("60000"),r.expected()); assertEquals(0,r.difference().signum());
        assertEquals(money("110000"),r.allocationTotal()); assertEquals(money("50000"),r.debt());
    }
    @Test void realShortfallAndUnsuccessfulPaymentRemainVisible() {
        var r=SettlementEvidenceService.compare(payment(cash,"CASH","SUCCESS","59999"),order,split);
        assertEquals("AMOUNT_MISMATCH",r.status()); assertEquals(money("-1"),r.difference());
        assertEquals("PAYMENT_OUTCOME_UNRESOLVED",SettlementEvidenceService.compare(
                payment(cash,"CASH","PENDING","60000"),order,split).status());
    }
    @Test void missingForeignOrWrongMethodAllocationFailsClosed() {
        for(var p:List.of(payment(null,"CASH","SUCCESS","110000"),payment(UUID.randomUUID(),"CASH","SUCCESS","60000"),
                payment(cash,"MANUAL_TRANSFER","SUCCESS","60000"),payment(debt,"DEBT","SUCCESS","50000"))) {
            var r=SettlementEvidenceService.compare(p,order,split);
            assertEquals("MISSING_ALLOCATION_EVIDENCE",r.status()); assertNull(r.expected()); assertNull(r.difference());
        }
        for (var foreign:List.of(List.of(leg(cash,"another-merchant",store,"CASH","60000")),
                List.of(leg(cash,merchant,"another-store","CASH","60000")),List.<PaymentAllocationSnapshot>of()))
            assertEquals("MISSING_ALLOCATION_EVIDENCE",SettlementEvidenceService.compare(
                    payment(cash,"CASH","SUCCESS","60000"),order,foreign).status());
    }
    @Test void malformedAllocationTotalIsNotMatchedEvenWhenLegAmountMatches() {
        var broken=List.of(leg(cash,merchant,store,"CASH","60000"),leg(debt,merchant,store,"DEBT","40000"));
        var r=SettlementEvidenceService.compare(payment(cash,"CASH","SUCCESS","60000"),order,broken);
        assertEquals("ALLOCATION_TOTAL_MISMATCH",r.status()); assertEquals(money("100000"),r.allocationTotal());
    }
    @Test void legacyReceiptStillComparesAgainstGrossWithoutAllocationEvidence() {
        var r=SettlementEvidenceService.compare(payment(null,"CASH","SUCCESS","110000"),order,List.of());
        assertEquals("ORDER_TOTAL",r.basis()); assertEquals("MATCHED_PAYMENT_ORDER",r.status());
        assertEquals(money("110000"),r.expected()); assertEquals(0,r.difference().signum()); assertNull(r.allocationTotal());
        assertEquals("AMOUNT_MISMATCH",SettlementEvidenceService.compare(
                payment(null,"CASH","SUCCESS","60000"),order,List.of()).status());
    }
    private PaymentAllocationSnapshot leg(UUID id,String owner,String point,String method,String amount){
        return new PaymentAllocationSnapshot(id.toString(),orderId,owner,point,method,money(amount));
    }
    private static PaymentTransaction payment(UUID allocation,String method,String status,String amount){
        var payment=new PaymentTransaction();
        payment.setAllocationId(allocation); payment.setPaymentMethod(method); payment.setStatus(status); payment.setAmount(money(amount));
        return payment;
    }
    private static BigDecimal money(String value){return new BigDecimal(value);}
}
