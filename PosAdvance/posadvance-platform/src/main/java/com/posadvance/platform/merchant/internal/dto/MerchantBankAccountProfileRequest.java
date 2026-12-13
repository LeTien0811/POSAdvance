package com.posadvance.platform.merchant.internal.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MerchantBankAccountProfileRequest {

    @NotBlank(message = "Store ID không được để trống")
    private String storeID;

    @NotBlank(message = "Mã ngân hàng không được để trống")
    @Size(max = 20, message = "Mã ngân hàng không được vượt quá 20 ký tự")
    private String bankCode;

    @NotBlank(message = "Số tài khoản ngân hàng không được để trống")
    @Size(min = 9, max = 18, message = "Số tài khoản ngân hàng phải từ 9-18 ký tự")
    private String bankAccountNumber;

    @NotBlank(message = "Tên tài khoản ngân hàng không được để trống")
    @Size(max = 200, message = "Tên tài khoản ngân hàng không được vượt quá 200 ký tự")
    private String bankAccountName;
}
