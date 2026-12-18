package com.posadvance.platform.membership.api.membership;

/** Các thao tác ghi identity được thực hiện trong transaction của caller. */
public interface MemberWriteApi {
    String resolveVerifiedIdentity(String subject);

    /**
     * Chỉ dùng trong transaction Setup Wizard sau khi kiểm tra điều kiện tạo doanh
     * nghiệp.
     */
    String resolveVerifiedOwnerIdentity(String subject);

    void emailVerification();
}
