package com.posadvance.platform.merchant.api.dto;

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

    @jakarta.validation.constraints.Size(max = 255)
    private String legalAddress;

    @NotBlank(message = "Người đại diện không được để trống")
    private String representativeName;

    private String taxCode;

    private String usinessRegistrationNo;

    private String phone;

    private String email;

    @NotBlank(message = "Múi giờ doanh nghiệp không được để trống")
    private String timeZoneId;
}
