package com.posadvance.platform.merchant.api.merchant;

import com.posadvance.platform.merchant.api.dto.CreateMerchantRequest;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.api.dto.UpdateMerchantRequest;
import com.posadvance.platform.merchant.internal.entity.Merchant;

public interface MerchantWriteApi {
    MerchantSummaryDto createMerchant(CreateMerchantRequest request);

    /** Chỉ chấp nhận Merchant do cùng subject tạo trong transaction hiện tại. */
    void requireCreatedForBootstrap(String merchantId, String subject);

    MerchantSummaryDto updateMerchant(String merchantId, UpdateMerchantRequest request);
} 
