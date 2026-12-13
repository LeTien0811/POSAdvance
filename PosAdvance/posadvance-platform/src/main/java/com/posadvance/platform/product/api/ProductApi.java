package com.posadvance.platform.product.api;

import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * Cổng đọc Product dùng chung cho Price, Inventory và Order.
 *
 * <p>Phạm vi tenant là bắt buộc: {@code merchantId} truyền vào chỉ là yêu cầu
 * cần đối chiếu với WorkingContext/actor đã xác minh và quan hệ ownership
 * Merchant–Product thật, không phải bằng chứng quyền truy cập. Các phương
 * thức tra cứu theo id (không có merchantId) phải suy ra Merchant từ actor
 * đã xác minh; biết id của Product thuộc Merchant khác không bao giờ đủ để
 * đọc dữ liệu. Mọi trường hợp thiếu ngữ cảnh, lệch tenant hoặc Product không
 * thuộc phạm vi đều phải fail-closed (rỗng/false) và không lộ existence của
 * tenant khác.</p>
 *
 * <p>Chưa có implementation: projection Product hiện tại chưa điền đủ
 * Category duy nhất, cờ theo dõi tồn kho, Product nguồn và trạng thái kích
 * hoạt tại Store, nên tạo adapter lúc này sẽ trình bày dữ liệu chưa xác minh
 * như dữ liệu thật. Việc nối implementation thuộc module sở hữu Product và
 * là BLOCKED_DECISION/dependency đã ghi trong báo cáo product-contract.</p>
 */
public interface ProductApi {

    /**
     * Lấy tóm tắt Product trong phạm vi một Merchant.
     *
     * @return tóm tắt nếu Product thuộc đúng Merchant, ngược lại rỗng
     */
    Optional<ProductSummaryDto> getProductSummary(String merchantId, String productId);

    /**
     * Lấy tóm tắt Product theo id trong phạm vi Merchant của actor đã xác minh.
     *
     * @return tóm tắt nếu thuộc phạm vi actor, ngược lại rỗng
     */
    Optional<ProductSummaryDto> getProductSummaryById(String productId);

    /**
     * Lấy tóm tắt nhiều Product theo id, chỉ gồm Product trong phạm vi actor.
     * Product ngoài phạm vi bị loại khỏi kết quả, không báo lỗi lộ existence.
     */
    Map<String, ProductSummaryDto> getProductSummariesByIds(Collection<String> productIds);

    /**
     * Kiểm tra Product có được kích hoạt bán tại Store hay không. Store phải
     * được xác minh thuộc Merchant của actor; {@code storeId} đơn lẻ không
     * phải quyền truy cập. Product không xác minh được trả {@code false}.
     */
    Map<String, Boolean> checkProductsEnabledAtStore(String storeId, Collection<String> productIds);

    /**
     * Kiểm tra Product thuộc đúng Merchant hay không, dựa trên quan hệ
     * ownership thật chứ không chỉ sự tồn tại của bản ghi Product.
     */
    boolean existsProduct(String merchantId, String productId);
}
