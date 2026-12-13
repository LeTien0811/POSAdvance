package com.posadvance.platform.merchant.internal.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class BusinessActivitiesRequest {
    @NotBlank(message = "Mã hoạt động không được để trống")
    private String code;
    @NotBlank(message = "Tên hoạt động không được để trống")
    private String name;
    @NotBlank(message = "Nhóm hoạt động không được để trống")
    private String groupCode;
    @NotBlank(message = "Mô tả không được để trống")
    private String description;
    @NotBlank(message = "Trạng thái không được để trống")
    private String status;
    @NotNull(message = "Thứ tự không được để trống")
    private int sortOrder;
}
