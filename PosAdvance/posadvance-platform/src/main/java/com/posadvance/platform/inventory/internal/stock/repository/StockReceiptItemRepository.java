package com.posadvance.platform.inventory.internal.stock.repository;

import com.posadvance.platform.inventory.internal.stock.entity.StockReceiptItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StockReceiptItemRepository extends JpaRepository<StockReceiptItem, String> {

    List<StockReceiptItem> findByReceiptId(String receiptId);
}
