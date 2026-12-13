package com.posadvance.platform.merchant.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data 
@Builder 
@NoArgsConstructor 
@AllArgsConstructor 
public class UpdateMerchantRequest {
    private String displayName;

    private String legalName;

    private String taxCode;

    private String businessRegistrationNo;

    private String legalAddress;

    private String representativeName;

    private String phone;

    private String email;
}
