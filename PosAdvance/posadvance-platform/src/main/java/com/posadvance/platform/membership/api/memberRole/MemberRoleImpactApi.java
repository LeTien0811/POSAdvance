package com.posadvance.platform.membership.api.memberRole;

import java.util.List;

/**
 * Nội bộ: caller phải xác minh quyền quản lý Role và giữ identity fence
 * cho toàn bộ subject trước khi thay đổi Role hoặc Member.
 */
public interface MemberRoleImpactApi {
    record Dependencies(long working, long invitations, long renewals, long legacyLinks) {
        public boolean hasAny() {
            return working > 0 || invitations > 0 || renewals > 0 || legacyLinks > 0;
        }
    }

    /** Dùng khi đã khóa Role để kiểm tra dependency trước lúc vô hiệu hóa. */
    Dependencies countRetirementDependencies(String roleId);

    record WorkingRoleUse(String workingId, String subject) {}

    List<WorkingRoleUse> currentWorkingRoleUses(String roleId);

    /**
     * Chuyển working assignment + liên kết role nghiệp vụ (domain khác
     * SYSTEM) từ role mẫu nguồn sang role đích trong transaction hiện tại.
     * Caller (catalogue hệ thống) đã giữ identity fence và khóa hai role;
     * luồng nghiệp vụ thường dùng MemberWorkingWriteApi.replaceRetiredRoles.
     * Trả số working đã chuyển.
     */
    long replaceWorkingAssignments(String fromRoleId, String toRoleId, String actor);

}
