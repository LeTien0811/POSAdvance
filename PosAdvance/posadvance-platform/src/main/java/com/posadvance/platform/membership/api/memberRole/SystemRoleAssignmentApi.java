package com.posadvance.platform.membership.api.memberRole;

import java.util.List;

/**
 * Liên kết SystemMembership với System Role (DEC-02/06/21).
 *
 * <p>
 * Membership module sở hữu bảng liên kết; Authorization quyết định Role
 * nào hợp lệ ở scope SYSTEM và permission nào được cấp. Gán/thu hồi phải
 * idempotent để provisioning/revocation xuyên service có thể retry an toàn:
 * gán lại cùng Role đang ACTIVE không tạo bản ghi trùng, thu hồi Role đã
 * thu hồi không lỗi. Caller phải đã xác thực actor hệ thống và quyền quản trị
 * trước khi gọi; API này không tự cấp quyền.
 */
public interface SystemRoleAssignmentApi {

    /** RoleId đang ACTIVE của một SystemMembership, không kèm Role đã thu hồi. */
    List<String> activeRoleIds(String systemMembershipId);

    /** Gán Role cho SystemMembership; đã có liên kết ACTIVE thì giữ nguyên. */
    void assign(String systemMembershipId, String roleId, String assignedBy);

    /** Thu hồi liên kết ACTIVE nếu có; không có thì coi như đã thu hồi. */
    void revoke(String systemMembershipId, String roleId, String revokedBy);

    /** Số System Member đang được gán role này (liên kết ACTIVE miền SYSTEM). */
    long countActiveAssignments(String roleId);

    /** MemberId đang được gán role miền SYSTEM, để dựng identity fence. */
    java.util.List<String> listActiveAssignmentMemberIds(String roleId);

    /**
     * Chuyển mọi liên kết ACTIVE miền SYSTEM từ role nguồn sang role đích
     * trong transaction hiện tại (caller đã giữ identity fence + khóa role).
     * Ai đã có role đích thì chỉ thu hồi role nguồn. Trả số member đã chuyển.
     */
    long replaceAssignments(String fromRoleId, String toRoleId, String actor);
}
