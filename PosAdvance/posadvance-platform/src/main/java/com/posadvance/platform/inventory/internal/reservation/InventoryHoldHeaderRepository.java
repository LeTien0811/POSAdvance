package com.posadvance.platform.inventory.internal.reservation;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.*;
interface InventoryHoldHeaderRepository extends JpaRepository<InventoryHoldHeader,UUID> {
    Optional<InventoryHoldHeader> findByMerchantIdAndStoreIdAndRequestKey(String merchant,String store,String key);
    @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select h from InventoryHoldHeader h where h.id=:id")
    Optional<InventoryHoldHeader> lock(@Param("id") UUID id);
}
