package com.posadvance.platform.membership.api;

/** Xác minh điều kiện setup trước khi tạo doanh nghiệp trong transaction. */
public interface MemberOnboardingApi {
    void requireSetupEligible();
}
