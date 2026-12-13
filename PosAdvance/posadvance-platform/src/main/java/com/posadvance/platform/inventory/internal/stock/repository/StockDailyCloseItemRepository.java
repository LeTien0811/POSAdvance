package com.posadvance.platform.inventory.internal.stock.repository;

import com.posadvance.platform.inventory.internal.stock.entity.StockDailyCloseItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StockDailyCloseItemRepository extends JpaRepository<StockDailyCloseItem, String> {

    List<StockDailyCloseItem> findByDailyCloseId(String dailyCloseId);
}
