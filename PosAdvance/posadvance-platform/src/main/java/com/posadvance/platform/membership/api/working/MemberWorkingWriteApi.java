package com.posadvance.platform.membership.api.working;

import java.time.LocalDate;
import java.util.List;

/** Các thao tác quản lý nhân viên; bootstrap Owner và tiếp nhận lời mời có contract riêng. */
public interface MemberWorkingWriteApi {
    WorkingContextView joinWorking(JoinWorkingRequest request);
    WorkingContextView activateWorking(String workingId, String reason);
    WorkingContextView terminateWorking(String workingId, String reason);
    WorkingContextView expireWorking(String workingId, String reason);
    WorkingContextView suspendMember(String workingId, String reason);
    WorkingContextView activateMember(String workingId, String reason);
    List<WorkingContextView> bulkSetMemberSuspended(List<String> workingIds, boolean suspended, String reason);
    /** Called during retirement while holding the transaction identity fence. */
    void replaceRetiredRoles(List<String> workingIds, String retiredRole, String replacementRole);
    WorkingContextView updateRole(String workingId, String roleId, String reason);
    List<WorkingContextView> bulkUpdateRole(List<String> workingIds, String roleId, String reason);
    WorkingContextView updateTimeWorking(String workingId, LocalDate start, LocalDate end, String zone, String reason);
}
