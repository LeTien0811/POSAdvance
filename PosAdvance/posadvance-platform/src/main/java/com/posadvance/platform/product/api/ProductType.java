package com.posadvance.platform.product.api;

/**
 * Danh sách cố định loại tài sản kế toán của Product (ARCH-01B), độc lập
 * GOODS/SERVICE và tracking (PRD-BR-06). FE chỉ chọn từ catalog này,
 * không nhập tự do; backend validate bằng enum.
 */
public enum ProductType {
    MERCHANDISE("Hàng hóa"),
    RAW_MATERIAL("Nguyên vật liệu"),
    TOOL_SUPPLY("Công cụ dụng cụ"),
    FINISHED_GOODS("Thành phẩm"),
    SERVICE("Dịch vụ"),
    OTHER("Khác");

    private final String labelVi;
    ProductType(String labelVi) { this.labelVi = labelVi; }
    public String labelVi() { return labelVi; }
}
