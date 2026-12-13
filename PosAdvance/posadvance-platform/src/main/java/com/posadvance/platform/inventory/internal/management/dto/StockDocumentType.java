package com.posadvance.platform.inventory.internal.management.dto;

public enum StockDocumentType {
    ALL,          // Toàn bộ các loại chứng từ
    RECEIPT,      // Phiếu nhập kho
    ISSUE,        // Phiếu xuất kho
    TRANSFER,     // Phiếu điều chuyển kho
    ADJUSTMENT    // Phiếu kiểm kê / điều chỉnh
}

