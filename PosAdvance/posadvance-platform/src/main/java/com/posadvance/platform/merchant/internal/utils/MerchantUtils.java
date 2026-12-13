package com.posadvance.platform.merchant.internal.utils;

import com.posadvance.platform.common.utils.EnumUtils;
import com.posadvance.platform.merchant.api.dto.MerchantStatus;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.internal.entity.Merchant;

public class MerchantUtils {
    public static MerchantSummaryDto mapMerchantSummaryDto(Merchant merchant) {
        return new MerchantSummaryDto(
                merchant.getMerchantId(),
                merchant.getDisplayName(),
                merchant.getTaxCode(),
                EnumUtils.fromString(MerchantStatus.class, merchant.getStatus()));
    }

}
