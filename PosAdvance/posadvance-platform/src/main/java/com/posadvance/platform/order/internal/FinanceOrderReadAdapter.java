package com.posadvance.platform.order.internal;

import com.posadvance.platform.finance.api.query.*;
import com.posadvance.platform.order.internal.entity.Order;
import com.posadvance.platform.order.internal.enums.OrderStatus;
import com.posadvance.platform.order.internal.repository.OrderRepository;
import org.springframework.beans.factory.annotation.Autowired;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.PageRequest;
import java.time.Instant;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

/** Order owns fulfillment of Finance's read needs. Does not call checkout,
 * OrderService or Finance, so neither the type graph nor bean graph cycles back. */
@Component
@Transactional(readOnly=true)
public class FinanceOrderReadAdapter implements PaymentOrderLookup {
    private final OrderRepository orders;
    private final EntityManager entityManager;
    @Autowired public FinanceOrderReadAdapter(OrderRepository orders,EntityManager entityManager) {
        this.orders=orders;this.entityManager=entityManager;
    }
    // Existing read-only fixture consumers remain compatible; mutation coordination fails closed without refresh.
    public FinanceOrderReadAdapter(OrderRepository orders){this(orders,null);}
    private Optional<UUID> uuid(String text) {try{return Optional.of(UUID.fromString(text));}catch(IllegalArgumentException|NullPointerException ex){return Optional.empty();}}
    private Set<String> scope(Collection<String> stores) {
        if(stores==null) return Set.of();
        return stores.stream().filter(s -> s!=null && !s.isBlank()).collect(Collectors.toSet());
    }
    @Override
    @Transactional(propagation=org.springframework.transaction.annotation.Propagation.MANDATORY)
    public Optional<PaymentOrderSnapshot> lockForPayment(String orderId,String paymentStoreId) {
        if(paymentStoreId==null || paymentStoreId.isBlank())return Optional.empty();
        return uuid(orderId).flatMap(orders::findByIdWithLock).map(o -> {
            if(entityManager==null)throw new IllegalStateException("Payment coordination refresh unavailable");
            // A previously loaded entity can be stale after waiting for the lock. Reload
            // the authoritative row, including status/reference, into this transaction's context.
            entityManager.refresh(o,LockModeType.PESSIMISTIC_WRITE);
            return o;
        }).filter(o -> paymentStoreId.equals(o.getStoreId())).map(this::snapshot);
    }
    @Override public Optional<PaymentOrderSnapshot> findForPayment(String orderId,String paymentStoreId) {
        if(paymentStoreId==null || paymentStoreId.isBlank()) return Optional.empty();
        return uuid(orderId).flatMap(orders::findById).filter(o -> paymentStoreId.equals(o.getStoreId())).map(this::snapshot);
    }
    @Override public Map<String,PaymentOrderSnapshot> findForStores(Collection<String> ids,Collection<String> storeIds) {
        Set<String> allowed=scope(storeIds);if(ids==null || ids.isEmpty() || allowed.isEmpty())return Map.of();
        var uuids=ids.stream().map(this::uuid).flatMap(Optional::stream).distinct().toList();if(uuids.isEmpty())return Map.of();
        return orders.findAllById(uuids).stream().filter(o -> allowed.contains(o.getStoreId()))
                .map(this::snapshot).collect(Collectors.toMap(PaymentOrderSnapshot::orderId,o -> o,(a,b)->a));
    }
    @Override public List<PaymentOrderSnapshot> findRecentPaidForStores(Collection<String> storeIds,int limit) {
        var allowed=scope(storeIds);if(allowed.isEmpty())return List.of();
        return orders.findRecentByStoreIdsAndStatus(allowed,OrderStatus.PAID,PageRequest.of(0,Math.min(Math.max(limit,1),100)))
                .stream().filter(o -> allowed.contains(o.getStoreId()) && o.getStatus()==OrderStatus.PAID).map(this::snapshot).toList();
    }
    private PaymentOrderSnapshot snapshot(Order o) {
        return new PaymentOrderSnapshot(o.getId().toString(),o.getMerchantId(),o.getStoreId(),o.getTotalAmount(),o.getStatus().name(),
                o.getCreatedAt()!=null?o.getCreatedAt().atZone(ZoneId.systemDefault()).toInstant():Instant.now(),
                o.getOrderCode(),o.getPaymentMethod()!=null?o.getPaymentMethod().name():null,o.getPaymentReference(),o.getCashierKeycloakUserId(),o.getCurrencyCode());
    }
}
