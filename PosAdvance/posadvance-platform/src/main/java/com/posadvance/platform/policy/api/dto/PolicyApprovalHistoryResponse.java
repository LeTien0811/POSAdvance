package com.posadvance.platform.policy.api.dto;

import lombok.*;

import java.util.List;
import java.util.UUID;

/**
 * Response DTO trả về danh sách lịch sử phê duyệt của một PolicyVersion.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PolicyApprovalHistoryResponse {
    private UUID versionId;
    private List<PolicyApprovalHistoryItemResponse> items;

    public UUID getVersionId() { return versionId; }
    public void setVersionId(UUID versionId) { this.versionId = versionId; }
    public List<PolicyApprovalHistoryItemResponse> getItems() { return items; }
    public void setItems(List<PolicyApprovalHistoryItemResponse> items) { this.items = items; }
}
