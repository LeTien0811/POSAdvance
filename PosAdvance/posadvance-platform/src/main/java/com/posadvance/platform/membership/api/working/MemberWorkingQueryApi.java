package com.posadvance.platform.membership.api.working;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface MemberWorkingQueryApi {
    Optional<WorkingContextView> ownCurrentWorking();
    Page<WorkingHistoryView> ownHistory(Pageable page);
    record DirectoryEntry(WorkingContextView work, String memberStatus, String statusReason, String displayName) {}
    DirectoryEntry memberDetail(String workingId);
    Page<DirectoryEntry> directory(String scope, String spaceId, String memberId, String keyword, Pageable page);
    Page<WorkingHistoryView> managedHistory(String scope, String spaceId, Pageable page);
    Page<WorkingContextView> findByPlace(String scope, String spaceId, Pageable page);
}
