package com.posadvance.platform.finance.internal;
import com.posadvance.platform.finance.api.*;
import com.posadvance.platform.finance.api.query.*;
import com.posadvance.platform.finance.internal.repository.PaymentTransactionRepository;
import com.posadvance.platform.common.exception.BusinessException;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.http.HttpStatus;
import java.util.*;
@Service @RequiredArgsConstructor @Transactional(propagation=Propagation.MANDATORY)
class ReservationPaymentSafety implements ReservationPaymentSafetyApi {
    private final PaymentOrderLookup orders;
    private final PaymentTransactionRepository payments;
    private final EntityManager em;
    public void requirePaidCash(String id,String merchant,String store){
        var order=locked(id,merchant,store);if(!"PAID".equals(order.status()) || order.totalAmount()==null || order.totalAmount().signum()<=0 || !"VND".equals(order.currencyCode()))throw denied();
        var rows=payments.findByOrderIdIn(List.of(id));if(rows.size()!=1)throw denied();var p=rows.getFirst();em.refresh(p);
        if(!id.equals(p.getOrderId()) || !store.equals(p.getStoreId()) || !"SUCCESS".equals(p.getStatus()) || !"CASH".equals(p.getPaymentMethod())
            || p.getPayosOrderCode()!=null || p.getAmount()==null || p.getAmount().compareTo(order.totalAmount())!=0)throw denied();
    }
    public void requireUnpaidCashRelease(String id,String merchant,String store){
        var order=locked(id,merchant,store);
        // Offline provenance excludes any provider initialization; all direct writers share this Order lock.
        if(!OfflinePaymentReference.matches(id,order.paymentReference()) || !payments.findByOrderIdIn(List.of(id)).isEmpty())throw denied();
        // A detached "can cancel" result does not prevent a later payment after this transaction ends.
        // Release is allowed only after authoritative cancellation has made further initialization impossible.
        if(!"CANCELLED".equals(order.status()))throw denied();
    }
    private PaymentOrderSnapshot locked(String id,String merchant,String store){
        if(id==null || merchant==null || store==null)throw denied();
        var o=orders.lockForPayment(id,store).orElseThrow(ReservationPaymentSafety::denied);
        if(!merchant.equals(o.merchantId()) || !store.equals(o.storeId()) || !id.equals(o.orderId()) || !"CASH".equals(o.paymentMethod()))throw denied();return o;
    }
    private static BusinessException denied(){return new BusinessException("RESERVATION_PAYMENT_SAFETY_UNVERIFIED",HttpStatus.CONFLICT);}
}
