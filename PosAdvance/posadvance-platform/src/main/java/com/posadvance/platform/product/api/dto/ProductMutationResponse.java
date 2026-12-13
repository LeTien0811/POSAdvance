package com.posadvance.platform.product.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Response HTTP cho mutation Product. Chỉ chứa trường backend thật sự
 * trả về: tạo nguyên tử trả productId/categoryId/status
 * (AtomicProductCreateApi.Result), sửa trả bản tóm tắt đã lưu
 * (ProductSummaryResponse), ngừng hoạt động trả productId/status.
 * Trường không có bằng chứng để trống, không chép lại request.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProductMutationResponse(
        String productId,
        String categoryId,
        String name,
        String description,
        String sku,
        String barcode,
        String unitCode,
        String status) {

    /** Ánh xạ kết quả tạo nguyên tử. */
    public static ProductMutationResponse created(String productId, String categoryId, String status) {
        return new ProductMutationResponse(productId, categoryId, null, null, null, null, null, status);
    }

    /** Ánh xạ bản tóm tắt sau khi sửa. */
    public static ProductMutationResponse fromSummary(ProductSummaryResponse summary) {
        return new ProductMutationResponse(summary.getProductId(), summary.getCategoryId(),
                summary.getName(), summary.getDescription(), summary.getSku(), summary.getBarcode(),
                summary.getUnitCode(), summary.getStatus());
    }

    /** Ánh xạ kết quả chuyển trạng thái. */
    public static ProductMutationResponse statusChanged(String productId, String status) {
        return new ProductMutationResponse(productId, null, null, null, null, null, null, status);
    }
}
