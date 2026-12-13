package com.posadvance.platform.product.api;

import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * Cổng đọc Product theo Merchant phục vụ Pricing và Inventory.
 *
 * <p>DTO tóm tắt duy nhất là {@link ProductSummaryDto} dùng chung toàn hệ
 * thống; không duy trì DTO tóm tắt song song. Mọi truy vấn lọc theo quan hệ
 * ownership Merchant–Product thật trước khi đếm/phân trang, merchantId
 * truyền vào không bao giờ chỉ được chép vào response. Các phương thức tra
 * theo id suy ra Merchant từ actor đã xác minh và fail-closed khi thiếu ngữ
 * cảnh, không lộ existence của Product thuộc Merchant khác.</p>
 */
public interface MerchantProductQueryApi {

    /** Tóm tắt Product nếu thuộc đúng Merchant, ngược lại rỗng. */
    Optional<ProductSummaryDto> getProductSummary(String merchantId, String productId);

    /** Tóm tắt Product theo id trong phạm vi Merchant của actor đã xác minh. */
    Optional<ProductSummaryDto> getProductSummaryById(String productId);

    /** Tóm tắt nhiều Product theo id, chỉ gồm Product trong phạm vi actor. */
    Map<String, ProductSummaryDto> getProductSummariesByIds(Collection<String> productIds);

    /** Kiểm tra quan hệ ownership Merchant–Product thật. */
    boolean existsProduct(String merchantId, String productId);

    /**
     * Tìm Product của Merchant cho Pricing/Inventory. Catalog thuộc phạm vi
     * Merchant dùng chung cho các Store; scope STORE bắt buộc kèm storeId và
     * caller chịu trách nhiệm xác minh quyền tại Store đó.
     */
    Page<ProductSummaryDto> searchProductsForPricing(
            String merchantId,
            String storeId,
            String scope,
            String categoryId,
            String status,
            String keyword,
            Pageable pageable);
}
