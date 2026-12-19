package com.posadvance.platform.category.api.dto;

import java.time.LocalDateTime;

import com.posadvance.platform.category.api.enums.ScopeEnum;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CategoryResponse {
    private String categoryId;
    private String code;
    private ScopeEnum scope;
    private String merchantId;
    private String activityCode;
    private String name;
    private String description;
    private String status;
    private Integer sortOrder;
    private Long version;
    // Product ACTIVE của đúng Merchant theo WorkingContext (Commit
    // 4/7, 2c): null khi GROUP xem tab SYSTEM mà chưa chọn Merchant
    // con (FE ẩn cột/hiện "—"), không tự chọn Merchant đầu tiên.
    private Long productCount;
    // Cờ Backend tính theo ma trận WorkingContext (mục 4.2): FE chỉ
    // phản ánh, không tự suy quyền ghi từ scope/merchantId client.
    private boolean editable;
    private boolean copyable;
    private boolean statusEditable;
    private String disabledReason;
    // Chỉ có ở response copy-customize: số Product duy nhất đã chuyển.
    private Integer movedProductCount;
    private String createdByMembershipId;
    private String updatedByMembershipId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public CategoryResponse(
            String categoryId,
            String merchantId,
            String name,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            Long productCount) {

        this.categoryId = categoryId;
        this.merchantId = merchantId;
        this.name = name;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.productCount = productCount;
    }
}
