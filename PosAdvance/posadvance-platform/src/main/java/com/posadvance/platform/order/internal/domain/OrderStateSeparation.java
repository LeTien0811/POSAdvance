package com.posadvance.platform.order.internal.domain;
import java.math.BigDecimal;
/** Tách trạng thái đơn theo DEC-10: order/fulfillment/service/payment/debt/refund/
 *  invoice/accounting/reconcile độc lập — không suy trạng thái này từ trạng thái kia. */
public final class OrderStateSeparation {
    private OrderStateSeparation() {}
    public enum FulfillmentState { NOT_STARTED, RESERVED, PARTIALLY_FULFILLED, FULFILLED, CANCELLED }
    public enum ServiceState { NONE, QUEUED, IN_PROGRESS, COMPLETED, RESCHEDULED, CANCELLED, OVERDUE }
    public enum PaymentState { UNPAID, DEPOSIT_PAID, PARTIALLY_PAID, PAID, REFUNDED, PARTIALLY_REFUNDED }
    public enum DebtState { NONE, OPEN, PARTIALLY_SETTLED, SETTLED, WRITTEN_OFF }
    public enum RefundState { NONE, REQUESTED, APPROVED, DISBURSED, REJECTED }
    public enum InvoiceState { NOT_REQUIRED, PENDING, ISSUED, CORRECTED }
    public enum AccountingState { NOT_POSTED, POSTED, CORRECTED }
    public enum ReconcileState { NOT_REQUIRED, PENDING, MATCHED, MISMATCHED }
    public record States(String orderStatus, FulfillmentState fulfillment, ServiceState service,
                         PaymentState payment, DebtState debt, RefundState refund,
                         InvoiceState invoice, AccountingState accounting, ReconcileState reconcile) {}
    /** Payment/debt suy từ bằng chứng tiền thật (đã thu, tổng phải thu), không từ order status. */
    public static PaymentState paymentState(BigDecimal totalDue, BigDecimal paid, BigDecimal refunded){
        if(refunded.signum()>0) return refunded.compareTo(paid)>=0?PaymentState.REFUNDED:PaymentState.PARTIALLY_REFUNDED;
        if(paid.signum()==0) return PaymentState.UNPAID;
        if(paid.compareTo(totalDue)>=0) return PaymentState.PAID;
        return PaymentState.PARTIALLY_PAID;
    }
    public static DebtState debtState(BigDecimal creditGranted, BigDecimal settled){
        if(creditGranted.signum()==0) return DebtState.NONE;
        if(settled.signum()==0) return DebtState.OPEN;
        return settled.compareTo(creditGranted)>=0?DebtState.SETTLED:DebtState.PARTIALLY_SETTLED;
    }
    /** Hủy đơn chưa fulfillment khác trả hàng đã fulfillment và hoàn tiền đã thu thật. */
    public static boolean canCancelUnfulfilled(FulfillmentState f){ return f==FulfillmentState.NOT_STARTED||f==FulfillmentState.RESERVED; }
    public static boolean canReturnFulfilled(FulfillmentState f){ return f==FulfillmentState.FULFILLED||f==FulfillmentState.PARTIALLY_FULFILLED; }
}
