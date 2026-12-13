package com.posadvance.platform.inventory.internal.reservation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Repository dòng giữ chỗ; mọi tổng reserved đều có scope Merchant/Store/Product. */
interface InventoryHoldLineRepository extends JpaRepository<InventoryHoldLine, UUID> {

    List<InventoryHoldLine> findByReservationIdOrderBySourceLineId(UUID id);

    @Query("select coalesce(sum(l.quantity),0) from InventoryHoldLine l, InventoryHoldHeader h "
            + "where l.reservationId=h.id and h.merchantId=:merchant and h.storeId=:store "
            + "and h.status='HELD' and h.createdAt>:cutoff and l.productId=:product")
    BigDecimal reserved(@Param("merchant") String merchant, @Param("store") String store,
                        @Param("product") String product, @Param("cutoff") Instant cutoff);

    /** Batch reserved còn active cho BUG-008; không N+1 và không rò tenant khác. */
    @Query("select h.storeId, l.productId, coalesce(sum(l.quantity),0) "
            + "from InventoryHoldLine l, InventoryHoldHeader h "
            + "where l.reservationId=h.id and h.merchantId=:merchant and h.storeId in :stores "
            + "and h.status='HELD' and h.createdAt>:cutoff and l.productId in :products "
            + "group by h.storeId, l.productId")
    List<Object[]> sumActiveReserved(@Param("merchant") String merchant,
                                     @Param("stores") Collection<String> stores,
                                     @Param("products") Collection<String> products,
                                     @Param("cutoff") Instant cutoff);

    @Query("select h.storeId, l.productId, coalesce(sum(t.quantity),0) "
            + "from InventoryHoldTransition t, InventoryHoldHeader h, InventoryHoldLine l "
            + "where t.reservationId=h.id and l.reservationId=h.id and t.sourceLineId=l.sourceLineId "
            + "and h.merchantId=:merchant and h.storeId in :stores "
            + "and h.status='HELD' and h.createdAt>:cutoff and l.productId in :products "
            + "group by h.storeId, l.productId")
    List<Object[]> sumSettled(@Param("merchant") String merchant,
                              @Param("stores") Collection<String> stores,
                              @Param("products") Collection<String> products,
                              @Param("cutoff") Instant cutoff);
}
