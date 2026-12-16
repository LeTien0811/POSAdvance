package com.posadvance.platform.group.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.group.api.CapabilityOperations;
import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import com.posadvance.platform.group.internal.repository.CapabilityDefinitionRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class CapabilityProviderRegistry {
    private final CapabilityDefinitionRepository definitions;
    private final ObjectProvider<CapabilityOperations> operations;

    List<Capability> activeCodes() {
        return definitions.findByStatusOrderByCode("ACTIVE").stream()
                .map(row -> Capability.valueOf(row.getCode())).toList();
    }

    CapabilityOperations activeProvider(Capability capability) {
        if (capability == null || !definitions.existsByCodeAndStatus(capability.name(), "ACTIVE")) return null;
        return providerForActiveCode(capability);
    }

    CapabilityOperations providerForActiveCode(Capability capability) {
        var matches = operations.stream().filter(item -> capability.equals(item.capability())).limit(2).toList();
        if (matches.size() > 1) throw conflict("GROUP_CAPABILITY_OWNER_AMBIGUOUS");
        return matches.isEmpty() ? null : matches.getFirst();
    }

    CapabilityOperations requireProvider(Capability capability) {
        var owner = activeProvider(capability);
        if (owner == null) throw conflict("GROUP_CAPABILITY_PROVIDER_MISSING");
        return owner;
    }

    private BusinessException conflict(String code) {
        return new BusinessException(code, HttpStatus.CONFLICT);
    }
}
