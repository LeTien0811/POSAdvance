package com.posadvance.platform.media.api;

/**
 * API Java của module media cho Đợt 3B gắn ảnh vào sản phẩm. Module
 * Product gọi trong transaction lưu sản phẩm; không import
 * repository/entity chéo module.
 *
 * Contract adopt mẫu SYSTEM ở Đợt 3B: sản phẩm Merchant (kể cả sản
 * phẩm initial_product=true trong bảng products duy nhất) chỉ kế thừa
 * secure_url của mẫu gốc dưới dạng read-only (publicId = null),
 * KHÔNG gọi verifyAndAttach lên media_asset đã ATTACHED vào mẫu gốc.
 * Muốn thay ảnh riêng thì upload ảnh mới qua endpoint Merchant rồi
 * verifyAndAttach theo miền MERCHANT.
 */
public interface MediaAssetApi {

    /**
     * Khóa dòng theo public_id FOR UPDATE, xác minh đúng miền/Merchant,
     * chuyển UNATTACHED -&gt; ATTACHED và trả secure_url chuẩn từ DB
     * (không dùng URL client gửi). Gắn lại cùng entity là idempotent;
     * gắn entity khác, UPLOADING/FAILED trả 409; sai miền/Merchant
     * hoặc không tồn tại trả lỗi không lộ tồn tại của tenant khác.
     */
    AttachedMedia verifyAndAttach(String domain, String merchantId, String publicId,
            String entityType, String entityId);

    record AttachedMedia(String publicId, String secureUrl) {
    }
}
