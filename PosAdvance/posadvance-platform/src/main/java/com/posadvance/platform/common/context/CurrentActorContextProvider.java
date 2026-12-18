package com.posadvance.platform.common.context;

/**
 * Cung cấp context đã xác minh của request hiện tại hoặc actor Workflow tin
 * cậy.
 * Context là snapshot bất biến, không phải bằng chứng quyền còn hiệu lực khi
 * ghi.
 * Luồng nền không được giả định context HTTP được truyền sang thread khác.
 */
public interface CurrentActorContextProvider {
    CurrentActorContext current();

    /** Đọc lại từ nguồn có thẩm quyền sau khi dữ liệu actor thay đổi. */
    default CurrentActorContext refresh() {
        throw new UnsupportedOperationException("CURRENT_CONTEXT_REFRESH_UNAVAILABLE");
    }
}
