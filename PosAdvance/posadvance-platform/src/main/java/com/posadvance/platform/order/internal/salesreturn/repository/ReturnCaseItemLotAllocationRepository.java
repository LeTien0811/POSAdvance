package com.posadvance.platform.order.internal.salesreturn.repository;

import com.posadvance.platform.order.internal.salesreturn.entity.ReturnCaseItemLotAllocation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface ReturnCaseItemLotAllocationRepository
        extends JpaRepository<ReturnCaseItemLotAllocation, UUID> {
    List<ReturnCaseItemLotAllocation> findByReturnCaseItemIdOrderByLotIdAsc(UUID returnCaseItemId);

    List<ReturnCaseItemLotAllocation> findByReturnCaseItemIdInOrderByLotIdAsc(
            Collection<UUID> returnCaseItemIds);
}
