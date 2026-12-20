package com.posadvance.platform.inventory.internal.reservation;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.*;
interface InventoryHoldHeaderRepository extends JpaRepository<InventoryHoldHeader,UUID> {
    Optional<InventoryHoldHeader> findByMerchantIdAndStoreIdAndRequestKey(String merchant,String store,String key);
    /** Hold HELD đã quá expiresAt, cũ nhất trước, cho job dọn hết hạn 6A-2. */
    @Query("select h.id from InventoryHoldHeader h where h.status='HELD' and h.expiresAt<=:now order by h.expiresAt,h.id")
    java.util.List<UUID> findDueIds(@Param("now") Instant now, org.springframework.data.domain.Pageable pageable);
    @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select h from InventoryHoldHeader h where h.id=:id")
    Optional<InventoryHoldHeader> lock(@Param("id") UUID id);
}
