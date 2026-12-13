package com.posadvance.platform.order.internal.service.checkout;

import com.posadvance.platform.order.internal.entity.Order;
import com.posadvance.platform.order.internal.enums.*;
import com.posadvance.platform.order.internal.cart.OrderReservationAuthority;
import com.posadvance.platform.order.internal.repository.*;
import com.posadvance.platform.inventory.api.InventoryHoldApi;
import com.posadvance.platform.finance.api.ReservationPaymentSafetyApi;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.*;
import java.util.*;

@Service @RequiredArgsConstructor
public class ReservationOrderLifecycle {
    private final OrderRepository orders;
    private final OrderLotAllocationRepository allocations;
    private final InventoryHoldApi holds;
    private final ReservationPaymentSafetyApi payment;
    private final EntityManager em;
    private final ApplicationEventPublisher events;
    @Transactional(propagation=Propagation.MANDATORY)
    public void paid(Order o){
        if(!"RESERVATION".equals(o.getInventoryFulfillmentMode()))return;
        if(o.getStatus()!=OrderStatus.PAID || o.getPaymentMethod()!=PaymentMethod.CASH)throw new IllegalStateException("RESERVATION_CASH_PAID_REQUIRED");
        // Flush PAID before Finance's locking read/refresh; it must not see a detached or dirty pre-payment state.
        em.flush();payment.requirePaidCash(o.getId().toString(),o.getMerchantId(),o.getStoreId());
        if(o.getReservationId()==null){
            if(o.getItems().stream().anyMatch(i->!"UNTRACKED".equals(i.getInventoryTrackingMode())))throw new IllegalStateException("ORDER_REQUIRED_HOLD_MISSING");
            o.setInventoryFulfillmentStatus("NO_PHYSICAL_STOCK_REQUIRED");return;
        }
        if(!"COMMITTED".equals(o.getInventoryFulfillmentStatus())){
            o.setInventoryFulfillmentStatus("PENDING_COMMIT");o.setInventoryFulfillmentError(null);em.flush();
            events.publishEvent(new ReservationFulfillmentRequested(o.getId()));
        }
    }
    @Transactional(propagation=Propagation.REQUIRES_NEW,rollbackFor=Exception.class)
    public void complete(UUID id){
        var o=locked(id);if(!"RESERVATION".equals(o.getInventoryFulfillmentMode()) || "COMMITTED".equals(o.getInventoryFulfillmentStatus()))return;
        if(!Set.of("PENDING_COMMIT","BLOCKED").contains(o.getInventoryFulfillmentStatus()) || o.getReservationId()==null)throw new IllegalStateException("RESERVATION_DURABLE_INTENT_REQUIRED");
        payment.requirePaidCash(id.toString(),o.getMerchantId(),o.getStoreId());
        var result=OrderReservationAuthority.within(o,em,()->holds.commitOwned(new InventoryHoldApi.Transition(o.getReservationId(),1,"COMMIT_"+id,id)));
        var physical=o.getItems().stream().filter(i->!"UNTRACKED".equals(i.getInventoryTrackingMode())).toList();
        if(result.costs().size()!=physical.size())throw new IllegalStateException("RESERVATION_COST_LINES_MISMATCH");
        for(var cost:result.costs()){
            var item=physical.stream().filter(i->i.getId().equals(cost.sourceLineId()) && i.getMerchantProductId().equals(cost.productId())
                && i.getQuantity().compareTo(cost.quantity())==0 && Objects.equals(i.getConfigurationId(),cost.configurationId())).findFirst().orElseThrow(()->new IllegalStateException("RESERVATION_COST_SCOPE_MISMATCH"));
            if(item.getBaseCogs()!=null && item.getBaseCogs().compareTo(cost.unitCost())!=0)throw new IllegalStateException("ORIGINAL_COST_IMMUTABLE");
            item.setBaseCogs(cost.unitCost());item.setLineCogs(cost.lineCogs());item.setCostEvidenceStatus("WAC_AT_PHYSICAL_COMMIT");
            item.setBatchDeductionMetadata("[\""+cost.movementId()+"\"]");
            for(var lot:cost.lots()){
                var a=com.posadvance.platform.order.internal.entity.OrderLotAllocation.builder().orderId(id).orderItemId(item.getId()).merchantId(o.getMerchantId()).storeId(o.getStoreId()).merchantProductId(item.getMerchantProductId())
                    .lotId(lot.lotId()).allocatedQty(lot.quantity()).unitCost(cost.unitCost()).pickingPolicy(lot.pickingPolicy()).certaintyLevel("RESERVATION_ORIGINAL_ALLOCATION").build();
                a.setConfigurationId(cost.configurationId());a.setReservationId(o.getReservationId());allocations.save(a);
            }
        }
        o.setInventoryFulfillmentStatus("COMMITTED");o.setInventoryFulfillmentError(null);em.flush();
    }
    @Transactional(propagation=Propagation.REQUIRES_NEW)
    public void blocked(UUID id){
        var o=locked(id);if("RESERVATION".equals(o.getInventoryFulfillmentMode()) && "PENDING_COMMIT".equals(o.getInventoryFulfillmentStatus())){
            o.setInventoryFulfillmentStatus("BLOCKED");o.setInventoryFulfillmentError("INVENTORY_FULFILLMENT_RECONCILIATION_REQUIRED");em.flush();
        }
    }
    @Transactional(propagation=Propagation.MANDATORY,rollbackFor=Exception.class)
    public void cancelled(Order o){
        if(!"RESERVATION".equals(o.getInventoryFulfillmentMode()) || o.getStatus()!=OrderStatus.CANCELLED)throw new IllegalStateException("RESERVATION_CANCELLED_SOURCE_REQUIRED");
        if("COMMITTED".equals(o.getInventoryFulfillmentStatus()))throw new IllegalStateException("COMMITTED_STOCK_REQUIRES_RETURN");
        em.flush();payment.requireUnpaidCashRelease(o.getId().toString(),o.getMerchantId(),o.getStoreId());
        if(o.getReservationId()!=null)OrderReservationAuthority.within(o,em,()->holds.release(new InventoryHoldApi.Transition(o.getReservationId(),1,"RELEASE_"+o.getId(),o.getId())));
        else if(o.getItems().stream().anyMatch(i->!"UNTRACKED".equals(i.getInventoryTrackingMode())))throw new IllegalStateException("ORDER_REQUIRED_HOLD_MISSING");
        o.setInventoryFulfillmentStatus("RELEASED");em.flush();
    }
    private Order locked(UUID id){var o=orders.findByIdWithLock(id).orElseThrow(()->new IllegalStateException("ORDER_FULFILLMENT_SOURCE_MISSING"));em.refresh(o,LockModeType.PESSIMISTIC_WRITE);return o;}
}
