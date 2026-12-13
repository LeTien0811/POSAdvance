package com.posadvance.platform.membership.api.working;

/** Các bước Setup Wizard cùng transaction tạo Merchant. */
public interface MemberWorkingBootstrapApi {
    WorkingContextView initializeGroupOwner(String memberId, String groupId);

    WorkingContextView initializeMerchantOwner(String memberId, String merchantId);

    WorkingContextView requireBootstrapOwner(String merchantId, String workingId);

    void enqueueBootstrapIdentity(String merchantId, String workingId);
}
