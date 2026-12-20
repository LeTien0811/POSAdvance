package com.posadvance.platform.inventory.internal.reservation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Truy vấn bằng chứng partial transition theo reservation. */
interface InventoryHoldTransitionRepository extends JpaRepository<InventoryHoldTransition, UUID> {
    List<InventoryHoldTransition> findByReservationIdOrderByCreatedAt(UUID reservationId);

    /** Batch transition của nhiều reservation, tránh N+1 khi tính phần còn lại của hold hết hạn. */
    List<InventoryHoldTransition> findByReservationIdIn(Collection<UUID> reservationIds);
}
