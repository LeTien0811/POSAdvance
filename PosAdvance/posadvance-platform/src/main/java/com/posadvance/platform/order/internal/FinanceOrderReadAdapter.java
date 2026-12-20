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
    @Override
    @Transactional(propagation=org.springframework.transaction.annotation.Propagation.MANDATORY)
    public Optional<PaymentAllocationSnapshot> findAllocationForPayment(
            String allocationId, String orderId, String paymentStoreId) {
        if (paymentStoreId == null || paymentStoreId.isBlank())
            return Optional.empty();
        if (entityManager == null)
            throw new IllegalStateException("Payment allocation lookup unavailable");
        // Dòng phân bổ bất biến (updatable=false) và vừa được checkout ghi
        // trong cùng transaction; đọc đúng dòng theo khóa chính, không suy
        // từ tổng đơn hay phương thức của đơn.
        return uuid(allocationId)
                .map(id -> entityManager.find(
                        com.posadvance.platform.order.internal.entity.OrderPaymentAllocation.class, id))
                .filter(a -> a != null && a.getOrder() != null
                        && a.getOrder().getId() != null
                        && a.getOrder().getId().toString().equals(orderId)
                        && paymentStoreId.equals(a.getStoreId()))
                .map(a -> new PaymentAllocationSnapshot(a.getId().toString(),
                        a.getOrder().getId().toString(), a.getMerchantId(), a.getStoreId(),
                        a.getPaymentMethod() == null ? null : a.getPaymentMethod().name(),
                        a.getAmount()));
    }
    @Override public Map<String,List<PaymentAllocationSnapshot>> findAllocationsForReconciliation(
            Collection<String> ids, Collection<String> storeIds, String merchantId) {
        var allowed=scope(storeIds);
        if (ids==null || ids.isEmpty() || allowed.isEmpty() || merchantId==null || merchantId.isBlank()) return Map.of();
        var orderIds=ids.stream().map(this::uuid).flatMap(Optional::stream).distinct().toList();
        if (orderIds.isEmpty()) return Map.of();
        if (entityManager==null) throw new IllegalStateException("Reconciliation allocation evidence unavailable");
        // Scalar projection: do not load Order items or payment collections per row.
        var allocations=entityManager.createQuery("""
                select a.id,o.id,a.merchantId,a.storeId,a.paymentMethod,a.amount
                from OrderPaymentAllocation a join a.order o
                where o.id in :orders and o.merchantId=:merchant and o.storeId in :stores
                order by o.id,a.sequenceNo
                """,Object[].class).setParameter("orders",orderIds).setParameter("merchant",merchantId)
                .setParameter("stores",allowed).getResultList();
        return allocations.stream().map(a -> new PaymentAllocationSnapshot(a[0].toString(),a[1].toString(),
                (String)a[2],(String)a[3],a[4]==null?null:a[4].toString(),(java.math.BigDecimal)a[5]))
                .collect(Collectors.groupingBy(PaymentAllocationSnapshot::orderId));
    }
    private PaymentOrderSnapshot snapshot(Order o) {
        return new PaymentOrderSnapshot(o.getId().toString(),o.getMerchantId(),o.getStoreId(),o.getTotalAmount(),o.getStatus().name(),
                o.getCreatedAt()!=null?o.getCreatedAt().atZone(ZoneId.systemDefault()).toInstant():Instant.now(),
                o.getOrderCode(),o.getPaymentMethod()!=null?o.getPaymentMethod().name():null,o.getPaymentReference(),o.getCashierKeycloakUserId(),o.getCurrencyCode());
    }
}
