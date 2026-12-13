package com.posadvance.platform.membership.api.working;

/** Nội bộ, chỉ gọi trong transaction nâng cấp Merchant Owner lên Group. */
public interface MemberWorkingUpgradeApi {
    WorkingContextView upgradeMerchantOwner(String merchantId, String groupId);
}
