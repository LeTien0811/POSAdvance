package com.posadvance.platform.policy.api.dto;

import java.util.UUID;

public record PolicyAffectedConsumerResponse(PolicyDecisionEvidenceReference reference, UUID merchantId, UUID storeId,
        String evidenceHash) { }
