package com.posadvance.platform.product.api;

/**
 * Cổng chính sách nhập lại kho đối với hàng bán bị trả lại.
 *
 * <p>Quyết định phải gắn đúng Merchant/Store/Product và kèm phiên bản chính
 * sách để lưu bằng chứng kiểm định. Caller hiện tại dùng ObjectProvider và
 * fail-closed khi không có bean, quyết định rỗng, lệch tenant hoặc thiếu
 * phiên bản chính sách.</p>
 *
 * <p>Chưa có implementation: quy tắc nhập lại theo loại Product/tình trạng
 * hàng và vòng đời phiên bản chính sách chưa được Owner chốt, nên đây là
 * BLOCKED_DECISION thay vì chính sách mặc định cho phép nhập lại.</p>
 */
public interface ProductRestockPolicyApi {

    /** Quyết định nhập lại kho kèm phạm vi tenant và phiên bản chính sách. */
    record Decision(boolean allowed, String merchantId, String storeId,
                    String merchantProductId, String policyVersion) {

        public Decision {
            if (merchantId == null || merchantId.isBlank()
                    || storeId == null || storeId.isBlank()
                    || merchantProductId == null || merchantProductId.isBlank()
                    || policyVersion == null || policyVersion.isBlank()) {
                throw new IllegalArgumentException("restock decision scope and policyVersion are required");
            }
        }
    }

    /** Đánh giá việc nhập lại kho cho một Product tại một Store cụ thể. */
    Decision evaluate(String merchantId, String storeId, String merchantProductId);
}
