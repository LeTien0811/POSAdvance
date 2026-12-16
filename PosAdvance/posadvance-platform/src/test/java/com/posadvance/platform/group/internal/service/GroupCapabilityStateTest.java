package com.posadvance.platform.group.internal.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.group.api.CapabilityOperations;
import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.group.api.GroupSummary;
import com.posadvance.platform.group.api.GroupWriteApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import com.posadvance.platform.group.internal.repository.CapabilityDefinitionRepository;
import com.posadvance.platform.group.internal.repository.GroupCapabilityPersistence;

/** BUG-002 phía lifecycle: provider thiếu/duplicate fail-closed, Effective tách bạch. NOT_RUN. */
class GroupCapabilityStateTest {
    @Test
    void effectiveRequiresSelectedEnabledReadinessAndActiveGroup() {
        assertTrue(GroupCapabilityLifecycle.effective(true, true, true, true));
        assertFalse(GroupCapabilityLifecycle.effective(false, true, true, true));
        assertFalse(GroupCapabilityLifecycle.effective(true, false, true, true));
        assertFalse(GroupCapabilityLifecycle.effective(true, true, false, true));
        assertFalse(GroupCapabilityLifecycle.effective(true, true, true, false));
    }

    @SuppressWarnings("unchecked")
    private GroupCapabilityLifecycle lifecycleWith(CapabilityOperations... providers) {
        var groups = mock(GroupQueryApi.class);
        when(groups.lockById("g1")).thenReturn(new GroupSummary("g1", "G", "Asia/Ho_Chi_Minh", "ACTIVE", 1L));
        ObjectProvider<CapabilityOperations> provider = mock(ObjectProvider.class);
        when(provider.stream()).thenAnswer(invocation -> Stream.of(providers));
        var definitions = mock(CapabilityDefinitionRepository.class);
        when(definitions.existsByCodeAndStatus("FINANCE", "ACTIVE")).thenReturn(true);
        return new GroupCapabilityLifecycle(mock(GroupWriteApi.class), groups,
                mock(OrganizationBranchApi.class), new CapabilityProviderRegistry(definitions, provider),
                mock(GroupCapabilityPersistence.class));
    }

    @Test
    void missingProviderFailsOperationalCheck() {
        var lifecycle = lifecycleWith();
        assertThrows(BusinessException.class,
                () -> lifecycle.requireOperational("g1", null, null, Capability.FINANCE));
    }

    @Test
    void duplicateProviderFailsOperationalCheck() {
        CapabilityOperations first = mock(CapabilityOperations.class);
        CapabilityOperations second = mock(CapabilityOperations.class);
        when(first.capability()).thenReturn(Capability.FINANCE);
        when(second.capability()).thenReturn(Capability.FINANCE);
        var lifecycle = lifecycleWith(first, second);
        assertThrows(BusinessException.class,
                () -> lifecycle.requireOperational("g1", null, null, Capability.FINANCE));
    }

    @Test
    void typedCodePreservesStringJsonAndAcceptsNewIdentifiers() throws Exception {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var code = mapper.readValue("\"EXAMPLE_CAPABILITY\"", Capability.class);
        org.junit.jupiter.api.Assertions.assertEquals(Capability.valueOf("EXAMPLE_CAPABILITY"), code);
        org.junit.jupiter.api.Assertions.assertEquals("\"EXAMPLE_CAPABILITY\"", mapper.writeValueAsString(code));
        assertThrows(IllegalArgumentException.class, () -> Capability.valueOf("invalid-code"));
        org.junit.jupiter.api.Assertions.assertEquals(code,
                org.springframework.core.convert.support.DefaultConversionService.getSharedInstance()
                        .convert("EXAMPLE_CAPABILITY", Capability.class));
    }

    @Test
    void bulkViewReadsCatalogueAndConfigurationOnceAndNeverCallsProviderForInactiveSelection() {
        var capability = Capability.valueOf("NEW_CAPABILITY");
        var inactive = Capability.valueOf("RETIRED_CAPABILITY");
        var registry = mock(CapabilityProviderRegistry.class);
        var persistence = mock(GroupCapabilityPersistence.class);
        var groups = mock(GroupQueryApi.class);
        var provider = mock(CapabilityOperations.class);
        when(registry.activeCodes()).thenReturn(java.util.List.of(capability));
        when(registry.providerForActiveCode(capability)).thenReturn(provider);
        when(provider.readinessScopes()).thenReturn(java.util.Set.of(CapabilityOperations.ReadinessScope.GROUP));
        when(provider.readyUnderLock("g1", null, null)).thenReturn(true);
        when(persistence.enabledCodes("g1")).thenReturn(java.util.Set.of(capability, inactive));
        when(groups.lockById("g1")).thenReturn(new GroupSummary("g1", "G", "Asia/Ho_Chi_Minh", "ACTIVE", 1L));
        var lifecycle = new GroupCapabilityLifecycle(mock(GroupWriteApi.class), groups,
                mock(OrganizationBranchApi.class), registry, persistence);

        var states = lifecycle.selectionStates("g1", null, null, java.util.List.of(capability, inactive));
        assertTrue(states.getFirst().effective());
        assertTrue(states.getLast().enabled());
        assertFalse(states.getLast().effective());
        org.mockito.Mockito.verify(registry).activeCodes();
        org.mockito.Mockito.verify(registry).providerForActiveCode(capability);
        org.mockito.Mockito.verifyNoMoreInteractions(registry);
        org.mockito.Mockito.verify(persistence).enabledCodes("g1");
        org.mockito.Mockito.verifyNoMoreInteractions(persistence);
    }

    @Test
    void legacyUpgradeRouteIsRetired() {
        assertThrows(ClassNotFoundException.class, () -> Class.forName(
                "com.posadvance.platform.group.internal.controller.GroupUpgradeController"));
    }
}
