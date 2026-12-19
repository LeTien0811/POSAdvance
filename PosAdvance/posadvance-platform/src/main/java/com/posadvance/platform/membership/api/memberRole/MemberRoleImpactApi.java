package com.posadvance.platform.membership.api.memberRole;

import java.util.Collection;
import java.util.List;
import java.util.Map;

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

    record WorkingRoleUse(String workingId, String subject, String workingScope, String workingSpaceId) {}

    List<WorkingRoleUse> currentWorkingRoleUses(String roleId);

    /**
     * Đếm người đang giữ từng role (working PENDING/WORKING), chỉ trong các
     * không gian caller đã xác minh thuộc nhánh WorkingContext của actor:
     * không lộ holder ở Merchant/Store khác dùng chung role pool. Tập rỗng
     * ở mọi chiều trả map rỗng, không sinh IN () rỗng.
     */
    Map<String, Long> countHoldersInSpaces(Collection<String> roleIds, Collection<String> groupIds,
            Collection<String> merchantIds, Collection<String> storeIds);

    /**
     * Chuyển working assignment + liên kết role nghiệp vụ (domain khác
     * SYSTEM) từ role mẫu nguồn sang role đích trong transaction hiện tại.
     * Caller (catalogue hệ thống) đã giữ identity fence và khóa hai role;
     * luồng nghiệp vụ thường dùng MemberWorkingWriteApi.replaceRetiredRoles.
     * Trả số working đã chuyển.
     */
    long replaceWorkingAssignments(String fromRoleId, String toRoleId, String actor);

}
