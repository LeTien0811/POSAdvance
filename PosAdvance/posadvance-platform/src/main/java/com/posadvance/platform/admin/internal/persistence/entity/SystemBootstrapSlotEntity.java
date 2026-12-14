package com.posadvance.platform.admin.internal.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Slot bootstrap dùng một lần cho Initial System Administrator và Independent Reviewer (V5.65). */
@Entity
@Table(name = "system_bootstrap_slot", schema = "admin_schema")
public class SystemBootstrapSlotEntity {
    @Id
    @Column(name = "slot_code", nullable = false, updatable = false, length = 32)
    private String slotCode;

    @Column(name = "state", nullable = false, length = 16)
    private String state;

    @Column(name = "claimed_subject", length = 128)
    private String claimedSubject;

    @Column(name = "claimed_membership_id")
    private UUID claimedMembershipId;

    @Column(name = "approval_evidence_hash", length = 64)
    private String approvalEvidenceHash;

    @Column(name = "activation_evidence_hash", length = 64)
    private String activationEvidenceHash;

    @Column(name = "claimed_at")
    private Instant claimedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    public String getSlotCode() { return slotCode; }
    public void setSlotCode(String slotCode) { this.slotCode = slotCode; }
    public String getState() { return state; }
    public void setState(String state) { this.state = state; }
    public String getClaimedSubject() { return claimedSubject; }
    public void setClaimedSubject(String claimedSubject) { this.claimedSubject = claimedSubject; }
    public UUID getClaimedMembershipId() { return claimedMembershipId; }
    public void setClaimedMembershipId(UUID claimedMembershipId) { this.claimedMembershipId = claimedMembershipId; }
    public String getApprovalEvidenceHash() { return approvalEvidenceHash; }
    public void setApprovalEvidenceHash(String approvalEvidenceHash) { this.approvalEvidenceHash = approvalEvidenceHash; }
    public String getActivationEvidenceHash() { return activationEvidenceHash; }
    public void setActivationEvidenceHash(String activationEvidenceHash) { this.activationEvidenceHash = activationEvidenceHash; }
    public Instant getClaimedAt() { return claimedAt; }
    public void setClaimedAt(Instant claimedAt) { this.claimedAt = claimedAt; }
    public Instant getClosedAt() { return closedAt; }
    public void setClosedAt(Instant closedAt) { this.closedAt = closedAt; }
}
