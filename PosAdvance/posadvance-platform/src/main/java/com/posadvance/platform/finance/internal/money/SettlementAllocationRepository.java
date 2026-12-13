package com.posadvance.platform.finance.internal.money;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Tra cứu phân bổ từ movement đã xác minh thuộc Merchant. */
public interface SettlementAllocationRepository extends JpaRepository<SettlementAllocation, UUID> {
    Optional<SettlementAllocation> findByObligationIdAndMovementId(UUID obligationId, UUID movementId);
}
