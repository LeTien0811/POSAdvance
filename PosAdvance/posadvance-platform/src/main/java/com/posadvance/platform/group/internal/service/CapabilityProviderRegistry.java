package com.posadvance.platform.group.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.group.api.CapabilityOperations;
import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Tra cứu provider sở hữu capability. So sánh bằng equals theo code vì
 * Capability là record, instance từ JSON/DB không cùng identity với hằng số.
 * Thiếu provider: đường ghi fail-closed, đường đọc nhận null để báo
 * readiness=false trung thực. Duplicate luôn fail-closed.
 */
@Component
@RequiredArgsConstructor
public class CapabilityProviderRegistry {
    private final ObjectProvider<CapabilityOperations> operations;

    public CapabilityOperations owner(Capability capability) {
        var matches = operations.stream()
                .filter(item -> capability.equals(item.capability()))
                .limit(2)
                .toList();
        if (matches.size() > 1) {
            throw new BusinessException("GROUP_CAPABILITY_OWNER_AMBIGUOUS", HttpStatus.CONFLICT);
        }
        return matches.isEmpty() ? null : matches.getFirst();
    }

    public CapabilityOperations requireOwner(Capability capability) {
        var owner = owner(capability);
        if (owner == null) {
            throw new BusinessException("GROUP_CAPABILITY_PROVIDER_MISSING", HttpStatus.CONFLICT);
        }
        return owner;
    }
}
