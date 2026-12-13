package com.posadvance.platform.policy.api.dto;

import com.posadvance.platform.policy.api.enums.PolicyApprovalDecision;
import java.time.Instant;
import java.util.UUID;

public record PolicyApprovalTraceResponse(UUID approvalId, UUID actorId, PolicyApprovalDecision decision,
        String approvedContentHash, String reason, Instant decidedAt) { }
