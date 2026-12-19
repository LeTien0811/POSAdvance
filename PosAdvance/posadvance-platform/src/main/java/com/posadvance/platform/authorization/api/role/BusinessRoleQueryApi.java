package com.posadvance.platform.authorization.api.role;

import com.posadvance.platform.authorization.api.dto.audit.RoleAuditResponse;
import com.posadvance.platform.authorization.api.dto.role.BusinessRolesResponse;
import com.posadvance.platform.authorization.api.dto.role.RoleSummaryDto;
import com.posadvance.platform.authorization.api.dto.role.InvitationRoleSnapshot;
import com.posadvance.platform.authorization.api.dto.role.HistoricalRoleSummary;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.Optional;
import java.util.List;
import com.posadvance.platform.common.context.CurrentActorContext;

public interface BusinessRoleQueryApi {
    /** Chỉ dùng để gắn Role Owner hệ thống trong transaction Setup Wizard. */
    String lockSystemMerchantOwnerRole();

    /** Chỉ dùng trong transaction nâng cấp Group Owner. */
    String lockSystemGroupOwnerRole();

    String lockSystemGroupOwnerRoleForSetup();

    /**
     * Kiểm tra Role Store và Permission còn hiệu lực cho đồng bộ identity nội bộ.
     */
    boolean isUsableForNativeStore(String roleId, String merchantId);

    /**
     * Kiểm tra Role tại giờ kích hoạt. Chỉ đọc và khóa Role/Permission trong
     * transaction.
     */
    void lockRoleForScheduledActivation(String roleId, String scope, String merchantId, String groupId);

    /** Nội bộ Workflow: caller xác minh actor và permission trước khi gọi. */
    InvitationRoleSnapshot inspectInvitationRole(CurrentActorContext actor, String roleId, String targetScope);

    /**
     * Kiểm tra role cho đúng tổ chức đích (Phương án A): role ngoài tầm nhìn
     * của nhánh đích trả 404, role nhìn thấy nhưng không gán được cho đích
     * trả 403 kèm lý do tiếng Việt. Gồm capability tổ chức đích, trần grant
     * classification và Owner đúng tổ chức đích.
     */
    InvitationRoleSnapshot inspectInvitationRole(CurrentActorContext actor, String roleId, String targetScope,
            String targetSpaceId);

    /**
     * Kiểm tra lại role theo tổ chức đích khi chấp nhận/gửi lại lời mời đã
     * được duyệt: không phụ thuộc vị trí hiện tại của issuer, chỉ dùng cờ
     * Owner đã đóng băng trong bằng chứng phê duyệt. Caller phải xác thực
     * approval proof và nhánh đích trước khi gọi.
     */
    InvitationRoleSnapshot inspectInvitationRoleForTarget(String roleId, String targetScope, String targetSpaceId,
            boolean verifiedOwner);

    /** Owner đã xác minh của đúng tổ chức đích, để đóng băng vào bằng chứng. */
    boolean verifiedOwnerForTarget(CurrentActorContext actor, String targetScope, String targetSpaceId);

    record InvitationCandidate(
            String roleId,
            String name,
            String roleScope,
            long version,
            boolean assignable,
            String disabledReason) {
        public InvitationCandidate(String roleId, String name, String roleScope, long version) {
            this(roleId, name, roleScope, version, true, null);
        }
    }

    /** Caller kiểm tra quyền mời và nhánh đích trước khi truy vấn. */
    List<InvitationCandidate> invitationCandidates(CurrentActorContext actor, String targetScope);

    /**
     * Role ứng viên cho đúng tổ chức đích theo Phương án A, kèm cờ
     * assignable/disabledReason để giao diện giải thích role không gán được.
     */
    List<InvitationCandidate> invitationCandidates(CurrentActorContext actor, String targetScope,
            String targetSpaceId);

    /** Chỉ gọi trong transaction ghi sau khi đã khóa actor và phân công đích. */
    RoleSummaryDto lockAssignableRole(String roleId, String targetMembershipId, String targetScope,
            String targetSpaceId);

    /**
     * Role thay thế khi ngừng dùng role cũ: caller đã giữ identity fence,
     * khóa branch và khóa cả hai role; kiểm tra lại trần grant
     * classification + capability theo Owner đúng tổ chức của actor có
     * MEMBER_ROLE_MANAGE (không đòi ROLE_ASSIGNMENT riêng).
     */
    RoleSummaryDto lockReplacementRole(String roleId, String targetMembershipId, String targetScope,
            String targetSpaceId);

    /**
     * Gia hạn giữ nguyên role: caller đã xác minh quản lý trực tiếp +
     * MEMBERSHIP_MANAGEMENT và khóa working; áp trần grant classification
     * theo Owner đúng tổ chức như gán mới, không grandfather PROTECTED.
     */
    RoleSummaryDto lockRenewalRole(String roleId, String targetMembershipId, String targetScope,
            String targetSpaceId);

    /**
     * Chỉ dùng trong transaction chuyển Member từ Role mẫu sang bản sao thuộc
     * Merchant.
     */
    void lockTemplateReplacement(String templateRoleId, String newRoleId, String merchantId);

    /**
     * Kiểm tra dữ liệu Role trong workspace hiện tại; không thay thế kiểm tra
     * quyền.
     */
    boolean isActiveInCurrentWorkspace(String roleId);

    /** Kiểm tra Role hiệu lực của actor đã được Member xác thực. */
    boolean hasActiveRole(CurrentActorContext actor);

    /** Tín hiệu về vị trí quản lý đang được giao, không dùng để cấp quyền. */
    boolean hasManagementResponsibility(String roleId, String managementCode, String approvalCode);

    /** Lấy Role đang gắn với actor hiện tại; không cấp quyền quản lý Role. */
    Optional<BusinessRolesResponse> findOwnActiveRole();

    /**
     * Lấy thông tin nhận diện hiện tại của Role trong lịch sử của chính identity đã
     * xác thực.
     */
    List<HistoricalRoleSummary> ownHistoricalRoles(String domain, String assignmentId);

    /**
     * Danh sách role Customer theo WorkingContext của actor; lọc
     * source (ALL|SYSTEM_TEMPLATE|ORGANIZATION), roleScope, status và
     * keyword nguyên văn trước phân trang.
     */
    Page<BusinessRolesResponse> search(Pageable page, String keyword, String source,
            String roleScope, String status);

    /** Catalogue role cấp hệ thống (System Portal), lọc theo cấp ADMIN/CUSTOMER. */
    Page<BusinessRolesResponse> searchSystemCatalogue(Pageable page, String level, String keyword);

    /** Batch tên role theo ID cho thư mục hệ thống; caller đã xác minh actor. */
    java.util.Map<String, String> findNamesByIds(java.util.Collection<String> roleIds);

    /** Tóm tắt role cho cột vai trò của danh bạ kỳ làm việc. */
    record RoleDirectorySummary(String roleId, String name, String code, String roleScope) {
    }

    /**
     * Batch tóm tắt role theo ID (tên chính, mã phụ, scope) chống N+1 cho
     * danh bạ; tập rỗng trả map rỗng, không sinh IN (). Caller đã xác minh
     * actor và phạm vi tổ chức của các kỳ làm việc.
     */
    java.util.Map<String, RoleDirectorySummary> findSummariesByIds(java.util.Collection<String> roleIds);

    /**
     * Đổi role cho kỳ làm việc đang tồn tại (commit 2 danh bạ): actor phải
     * có quyền gán role thật ROLE_ASSIGN, role đích qua Phương án A (PRESET
     * hợp lệ, role dùng chung pool, role riêng chính không gian đích),
     * capability tổ chức đích và trần grant classification (PROTECTED chỉ
     * Owner đúng tổ chức đích). Chỉ gọi trong transaction ghi sau khi đã
     * khóa actor, member và dòng kỳ làm việc.
     */
    RoleSummaryDto lockRoleForWorkingChange(String roleId, String targetMembershipId, String targetScope,
            String targetSpaceId);

    BusinessRolesResponse detail(String roleId);

    Page<RoleAuditResponse> history(String roleId, Pageable page);

    /** Lịch sử Role trong Merchant hiện tại, có kiểm tra quyền và phạm vi actor. */
    Page<RoleAuditResponse> historyForMember(String membershipId, Pageable page);
}
