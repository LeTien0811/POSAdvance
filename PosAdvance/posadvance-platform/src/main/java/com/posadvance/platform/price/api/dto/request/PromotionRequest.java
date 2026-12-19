package com.posadvance.platform.price.api.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

import com.posadvance.platform.price.internal.enums.PromotionConflictPolicy;
import com.posadvance.platform.price.internal.enums.PromotionScopeType;


@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PromotionRequest {

    @NotBlank(message = "Tên chương trình khuyến mãi không được để trống")
    private String name;

    private String description;

    @NotNull(message = "Phạm vi khuyến mãi (scopeType: MERCHANT, STORE) không được để trống")
    private PromotionScopeType scopeType;

    @NotNull(message = "Thời điểm bắt đầu (startsAt) không được để trống")
    private LocalDateTime startsAt;

    @NotNull(message = "Thời điểm kết thúc (endsAt) không được để trống")
    private LocalDateTime endsAt;

    private List<String> storeIds;

    @Valid
    private List<PromotionItemRequest> items;

    @Builder.Default
    private PromotionConflictPolicy conflictPolicy = PromotionConflictPolicy.BEST_PRICE;

    @Builder.Default
    private Integer priority = 0;

    private String stackingGroup;

    /**
     * Chương trình khuyến mãi tập trung (ngoại lệ trần giảm 50%):
     * true bắt buộc kèm legalReference không rỗng (Đợt 5 Commit 1).
     */
    @Builder.Default
    private Boolean concentratedProgram = false;

    /** Căn cứ pháp lý của chương trình tập trung, tối đa 500 ký tự. */
    private String legalReference;

    /**
     * Phiên bản client đã đọc (Đợt 5 Commit 2b): bắt buộc khi sửa
     * chương trình đã tồn tại (thiếu 400, lệch 409), bỏ qua khi tạo
     * mới. FE lấy từ trường version của PromotionResponse.
     */
    private Long expectedVersion;

    /** Lý do thay đổi tùy chọn khi sửa nháp, tối đa 500 ký tự, ghi audit. */
    @Size(max = 500, message = "Lý do tối đa 500 ký tự")
    private String reason;

    /**
     * Ngân sách khuyến mãi tối đa; null khi tạo = không giới hạn,
     * null khi sửa = giữ nguyên. Không được âm và không thấp hơn
     * phần ngân sách đã claim.
     */
    private java.math.BigDecimal budgetAmount;
}
