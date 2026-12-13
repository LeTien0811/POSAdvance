package com.posadvance.platform.inventory.internal.stock.repository;

import com.posadvance.platform.inventory.internal.stock.entity.StockTakeAdjustmentItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StockTakeAdjustmentItemRepository extends JpaRepository<StockTakeAdjustmentItem, String> {

    List<StockTakeAdjustmentItem> findByAdjustmentId(String adjustmentId);
}
