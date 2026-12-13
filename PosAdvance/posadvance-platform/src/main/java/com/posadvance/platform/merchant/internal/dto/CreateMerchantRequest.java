package com.posadvance.platform.merchant.internal.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateMerchantRequest {

    @NotBlank(message = "Tên hiển thị không được để trống")
    private String displayName;

    @NotBlank(message = "Tên doanh nghiệp không được để trống")
    private String legalName;

    @NotBlank(message = "Địa chỉ doanh nghiệp không được để trống")
    private String legalAddress;

    @NotBlank(message = "Người đại diện không được để trống")
    private String representativeName;
}
