package com.posadvance.platform.price.api.dto.request;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Thân yêu cầu cho publish/cancel/clone chương trình khuyến mãi
 * (Đợt 5 Commit 2b). expectedVersion bắt buộc mọi ghi sửa trạng
 * thái: thiếu 400 PROMOTION_EXPECTED_VERSION_REQUIRED, lệch 409
 * PROMOTION_VERSION_CONFLICT. reason bắt buộc 1..500 sau trim khi
 * CANCEL, tùy chọn khi PUBLISH/CLONE (Mục 10.5). name chỉ dùng khi
 * CLONE để đặt tên bản nháp mới, vắng thì sao chép tên gốc.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PromotionActionRequest {

    private Long expectedVersion;

    @Size(max = 500, message = "Lý do tối đa 500 ký tự")
    private String reason;

    private String name;
}
