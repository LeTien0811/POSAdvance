package com.posadvance.platform.product.api.spi;

import java.util.Collection;
import java.util.Map;

/**
 * SPI tra cứu tóm tắt Category phục vụ hiển thị Product/Inventory.
 *
 * <p>Chữ ký hiện tại không mang merchantId nên implementation bắt buộc suy ra
 * Merchant từ WorkingContext/actor đã xác minh và chỉ trả Category SYSTEM
 * dùng chung hoặc Category thuộc đúng Merchant đó; Category của Merchant
 * khác bị loại khỏi kết quả để không lộ metadata xuyên tenant. Thiếu actor
 * đã xác minh phải fail-closed.</p>
 *
 * <p>Category module đã cài đặt cùng chữ ký trên CategoryQueryApi với đúng
 * nghĩa vụ scope này; caller Inventory gọi qua cổng đó. Interface SPI này
 * giữ vai trò contract shape dùng chung cho kiểu tóm tắt.</p>
 */
public interface CategoryLookupSpi {

    /** Tóm tắt Category tối thiểu cho hiển thị, không chứa dữ liệu tenant khác. */
    record CategorySummary(String categoryId, String name) {

        public CategorySummary {
            if (categoryId == null || categoryId.isBlank() || name == null || name.isBlank()) {
                throw new IllegalArgumentException("categoryId and name are required");
            }
        }
    }

    /** Tóm tắt Category theo id trong phạm vi actor, khóa theo categoryId. */
    Map<String, CategorySummary> getCategorySummaries(Collection<String> categoryIds);
}
