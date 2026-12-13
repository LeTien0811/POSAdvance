package com.posadvance.platform.policy.api.dto;

import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Chi tiết một quyết định phê duyệt / từ chối trong lịch sử.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PolicyApprovalHistoryItemResponse {
    private UUID approvalId;
    private String decision;
    private UUID decidedBy;
    private Instant decidedAt;
    private String reason;
    private String approvedContentHash;

    public UUID getApprovalId() { return approvalId; }
    public void setApprovalId(UUID approvalId) { this.approvalId = approvalId; }
    public String getDecision() { return decision; }
    public void setDecision(String decision) { this.decision = decision; }
    public UUID getDecidedBy() { return decidedBy; }
    public void setDecidedBy(UUID decidedBy) { this.decidedBy = decidedBy; }
    public Instant getDecidedAt() { return decidedAt; }
    public void setDecidedAt(Instant decidedAt) { this.decidedAt = decidedAt; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getApprovedContentHash() { return approvedContentHash; }
    public void setApprovedContentHash(String approvedContentHash) { this.approvedContentHash = approvedContentHash; }
}
