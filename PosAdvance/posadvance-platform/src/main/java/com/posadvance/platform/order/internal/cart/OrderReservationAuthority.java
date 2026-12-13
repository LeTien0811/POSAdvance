package com.posadvance.platform.order.internal.cart;

import com.posadvance.platform.order.internal.entity.Order;
import jakarta.persistence.*;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.UUID;
import java.util.function.Supplier;

public final class OrderReservationAuthority {
    private OrderReservationAuthority() {}
    private static final ThreadLocal<Order> SOURCE=new ThreadLocal<>();
    public static <T>T within(Order order,EntityManager em,Supplier<T> action){
        if(!TransactionSynchronizationManager.isActualTransactionActive() || TransactionSynchronizationManager.isCurrentTransactionReadOnly()
            || order==null || !em.contains(order) || em.getLockMode(order)!=LockModeType.PESSIMISTIC_WRITE
            || !"RESERVATION".equals(order.getInventoryFulfillmentMode()) || order.getReservationId()==null || SOURCE.get()!=null)
            throw new IllegalStateException("ORDER_RESERVATION_LOCK_AUTHORITY_REQUIRED");
        SOURCE.set(order);try{return action.get();}finally{SOURCE.remove();}
    }
    static Order current(UUID id,EntityManager em){var o=SOURCE.get();return o!=null && o.getId().equals(id) && em.contains(o)
        && em.getLockMode(o)==LockModeType.PESSIMISTIC_WRITE && TransactionSynchronizationManager.isActualTransactionActive()?o:null;}
}
