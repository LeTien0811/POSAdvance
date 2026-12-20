package com.posadvance.platform.inventory.internal.inventory.repository;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryBalance;
import jakarta.persistence.*;
import org.springframework.transaction.annotation.*;
import java.math.BigDecimal;
/** Spring Data fragment: all current aggregate SALE/issue/transfer/count reductions pass this boundary. */
public class ReservedStockWriterImpl implements ReservedStockWriter {
    @PersistenceContext private EntityManager em;
    @org.springframework.beans.factory.annotation.Value("${inventory.reservation.payment-ttl-minutes:30}")
    private long paymentTtlMinutes;
    @Override @Transactional(propagation=Propagation.MANDATORY)
    public int atomicDeductStock(String id,BigDecimal quantity){
        if(id==null || quantity==null || quantity.signum()<=0)return 0;
        var balance=em.find(InventoryBalance.class,id,LockModeType.PESSIMISTIC_WRITE);if(balance==null)return 0;
        em.refresh(balance,LockModeType.PESSIMISTIC_WRITE);
        BigDecimal reserved=activeReservedQuantity(balance.getMerchantId(),balance.getStoreId(),balance.getMerchantProductId());
        if(reserved.signum()<0)return 0;
        long heldLots=em.createQuery("select count(a) from InventoryHoldLot a,InventoryHoldHeader h where a.reservationId=h.id and h.status='HELD' and h.merchantId=:m and h.storeId=:s and a.productId=:p",Long.class)
            .setParameter("m",balance.getMerchantId()).setParameter("s",balance.getStoreId()).setParameter("p",balance.getMerchantProductId()).getSingleResult();
        if(heldLots>0)return 0; // No explicit lot evidence in this legacy aggregate-only writer.
        em.flush();
        int changed=em.createQuery("update InventoryBalance b set b.onHandQty=b.onHandQty-:quantity,b.version=b.version+1 where b.id=:id and b.onHandQty>=:required")
            .setParameter("quantity",quantity).setParameter("id",id).setParameter("required",quantity.add(reserved)).executeUpdate();
        // Preserve the former @Modifying(clearAutomatically=true) behavior; no Movement or valuation is written here.
        em.clear();return changed;
    }
    @Override @Transactional(propagation=Propagation.MANDATORY)
    public BigDecimal activeReservedQuantity(String merchantId,String storeId,String productId){
        java.time.Instant cutoff=java.time.Instant.now().minus(java.time.Duration.ofMinutes(paymentTtlMinutes));
        BigDecimal reserved=em.createQuery("select coalesce(sum(l.quantity),0) from InventoryHoldLine l,InventoryHoldHeader h where l.reservationId=h.id and h.status='HELD' and h.createdAt>:cutoff and h.merchantId=:merchant and h.storeId=:store and l.productId=:product",BigDecimal.class)
            .setParameter("cutoff",cutoff).setParameter("merchant",merchantId).setParameter("store",storeId).setParameter("product",productId).getSingleResult();
        BigDecimal settled=em.createQuery("select coalesce(sum(t.quantity),0) from InventoryHoldTransition t,InventoryHoldHeader h,InventoryHoldLine l where t.reservationId=h.id and l.reservationId=h.id and t.sourceLineId=l.sourceLineId and h.status='HELD' and h.createdAt>:cutoff and h.merchantId=:merchant and h.storeId=:store and l.productId=:product",BigDecimal.class)
            .setParameter("cutoff",cutoff)
            .setParameter("merchant",merchantId).setParameter("store",storeId).setParameter("product",productId).getSingleResult();
        return reserved.subtract(settled);
    }
}
