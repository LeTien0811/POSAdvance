package com.posadvance.platform.group.api;

/** Nội bộ: chỉ gọi trong transaction Setup Wizard hoặc nâng cấp Owner lịch sử. */
public interface GroupWriteApi {
    GroupSummary createForSetup(String memberId, String name, String timeZoneId);

    GroupSummary requireCreatedForSetup(String groupId, String memberId);

    GroupSummary createForOwnerUpgrade(String merchantId, String name, String timeZoneId);

    /** Đối chiếu Group vừa tạo trong transaction nâng cấp hiện tại. */
    void requireCreatedForOwnerUpgrade(String groupId, String merchantId, String subject);
}
