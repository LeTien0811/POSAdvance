package com.posadvance.platform.inventory.internal.reservation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/** Truy vấn bằng chứng partial transition theo reservation. */
interface InventoryHoldTransitionRepository extends JpaRepository<InventoryHoldTransition, UUID> {
    List<InventoryHoldTransition> findByReservationIdOrderByCreatedAt(UUID reservationId);
}
