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

}
