package com.posadvance.platform.membership.api;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.membership.api.dto.MemberWorkingSpaceDto;
import java.util.Optional;
import java.util.List;
import com.posadvance.platform.membership.api.working.WorkingContextView;


public interface MemberContextApi {

    /** Đọc kỳ WORKING hợp lệ của chính actor; không tự cấp quyền. */
    Optional<WorkingContextView> findCurrentWorking(CurrentActorContext actor);

    /** Khóa kỳ WORKING trong transaction ghi và kiểm tra lại thời hạn. */
    Optional<WorkingContextView> lockCurrentWorking(CurrentActorContext actor);

    /** Kiểm tra participant Workflow từ bằng chứng đã lưu, không dùng JWT của request khác. */
    Optional<WorkingContextView> findWorkflowWorking(CurrentActorContext actor);

    Optional<WorkingContextView> lockWorkflowWorking(CurrentActorContext actor);

    MemberWorkingSpaceDto findMemberWorkspace(String subject);

    CurrentActorContext initMemberContext();

    CurrentActorContext initMemberContext(MembershipDomain domain, String merchantId, String storeId);

    /** Đọc lại context của user hiện tại; không thay thế kiểm tra và khóa khi ghi. */
    CurrentActorContext refreshCurrentContext(CurrentActorContext current);

    /** Đọc liên kết Role ACTIVE của chính actor; Authorization kiểm tra Role và Permission. */
    Optional<String> findOwnActiveRoleId(CurrentActorContext current);

    /** Khóa actor và liên kết Role hiện tại trong transaction ghi. */
    Optional<String> lockOwnActiveRoleId(CurrentActorContext current);

    /**
     * Đọc lại người tham gia từ yêu cầu Workflow đã được xác thực và lưu trong hệ thống.
     * Kết quả chỉ là dữ liệu Member, không chứng minh caller được phép mạo danh hay thực hiện thao tác.
     */
    CurrentActorContext resolveWorkflowMember(CurrentActorContext savedContext);

    /** Chỉ đọc Role của người tham gia Workflow đã được xác minh từ yêu cầu lưu trong hệ thống. */
    Optional<String> findWorkflowActiveRoleId(CurrentActorContext savedContext);

    Optional<String> lockWorkflowActiveRoleId(CurrentActorContext savedContext);

    /** Khóa và đối chiếu người tham gia Workflow trong transaction ghi. */
    CurrentActorContext lockWorkflowMember(CurrentActorContext savedContext);

    /** Nội bộ Workflow: chỉ trả context của Member đang làm việc trong phạm vi. */
    List<CurrentActorContext> findGroupWorkflowMembers(String groupId);

    List<CurrentActorContext> findWorkflowMembers(String merchantId, String storeId);

    /** Nội bộ Workflow: email gắn với Member đang làm việc đã xác minh lại. */
    Optional<String> findWorkflowContactEmail(CurrentActorContext actor);

    /** Chỉ dùng trong transaction ghi; khóa dữ liệu context và từ chối nếu context đã thay đổi. */
    CurrentActorContext lockCurrentContext(CurrentActorContext current);
    /** Verifies current Group ownership for status management even when Group access is suspended. */
    String lockAuthenticatedGroupOwnerForStatus(String groupId);
}
