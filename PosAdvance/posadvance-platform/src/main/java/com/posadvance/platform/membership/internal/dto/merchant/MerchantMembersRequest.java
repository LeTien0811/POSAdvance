package com.posadvance.platform.membership.internal.dto.merchant;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantMembersRequest {
    private String merchantId;
    private String storeId;

    public MerchantMembersRequest() {}

    public MerchantMembersRequest(String merchantId, String storeId) {
        this.merchantId = merchantId;
        this.storeId = storeId;
    }
}

