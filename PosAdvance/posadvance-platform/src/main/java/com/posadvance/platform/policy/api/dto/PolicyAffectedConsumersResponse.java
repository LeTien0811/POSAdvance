package com.posadvance.platform.policy.api.dto;

import java.util.List;

public record PolicyAffectedConsumersResponse(String availability, String diagnosticCode,
        List<PolicyAffectedConsumerResponse> content, Long totalElements, int page, int size) {
    public PolicyAffectedConsumersResponse { content = List.copyOf(content); }
}
