package com.posadvance.platform.inventory.internal.stock.repository;

import com.posadvance.platform.inventory.internal.stock.entity.StockIssueItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StockIssueItemRepository extends JpaRepository<StockIssueItem, String> {

    List<StockIssueItem> findByVoucherId(String voucherId);
}
