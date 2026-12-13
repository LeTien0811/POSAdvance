package com.posadvance.platform.merchant.api.merchant;

import com.posadvance.platform.merchant.api.dto.CreateMerchantRequest;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;

/** Quản lý binding Merchant–Group theo nguồn đã xác minh. */
public interface MerchantGroupAssignmentApi {
    MerchantSummaryDto createChildMerchant(String groupId, CreateMerchantRequest request);

    void linkForSetup(String merchantId, String groupId, String memberId);

    void linkForOwnerUpgrade(String merchantId, String groupId);
}
