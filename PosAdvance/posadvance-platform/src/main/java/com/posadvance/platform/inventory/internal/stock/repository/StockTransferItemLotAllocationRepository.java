package com.posadvance.platform.inventory.internal.stock.repository;

import com.posadvance.platform.inventory.internal.stock.entity.StockTransferItemLotAllocation;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface StockTransferItemLotAllocationRepository
        extends JpaRepository<StockTransferItemLotAllocation, UUID> {

    List<StockTransferItemLotAllocation> findByTransferItemIdInOrderByTransferItemIdAscSequenceNoAsc(
            Collection<String> transferItemIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM StockTransferItemLotAllocation a "
            + "WHERE a.transferItem.id IN :transferItemIds "
            + "ORDER BY a.transferItem.id ASC, a.sequenceNo ASC")
    List<StockTransferItemLotAllocation> findByTransferItemIdInForUpdate(
            @Param("transferItemIds") Collection<String> transferItemIds);
}
