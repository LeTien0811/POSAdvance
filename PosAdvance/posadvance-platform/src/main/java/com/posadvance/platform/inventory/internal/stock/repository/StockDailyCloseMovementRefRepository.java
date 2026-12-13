package com.posadvance.platform.inventory.internal.stock.repository;

import com.posadvance.platform.inventory.internal.stock.entity.StockDailyCloseMovementRef;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Set;

public interface StockDailyCloseMovementRefRepository extends JpaRepository<StockDailyCloseMovementRef, String> {

    List<StockDailyCloseMovementRef> findByDailyCloseId(String dailyCloseId);

    boolean existsByMovementId(String movementId);

    @Query("SELECT r.movementId FROM StockDailyCloseMovementRef r WHERE r.dailyClose.storeId = :storeId")
    Set<String> findClosedMovementIdsByStoreId(@Param("storeId") String storeId);
}
