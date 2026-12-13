package com.posadvance.platform.authorization.api.role;

/** Ghi lịch sử thay đổi Role trong transaction của nghiệp vụ đã được phân quyền. */
public interface RoleAuditWriteApi {
    void recordMemberRoleChange(String targetMembershipId, String roleId, String action,
            String beforeRoleId, String afterRoleId);

    void recordWorkTermination(String targetMembershipId, String assignmentId);

    /** Caller xác minh token lời mời và receipt trước khi ghi audit người nhận. */
    void recordInvitationRecipientChange(String merchantId, String invitationId, String action, String membershipId);

    /** Caller xác minh quyền và phạm vi lời mời trước khi ghi audit quản lý. */
    void recordInvitationManagerChange(String merchantId, String invitationId, String action);
}
