package com.posadvance.platform.group.internal.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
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
        var persistence = mock(GroupCapabilityPersistence.class);
        when(persistence.definitionActive(org.mockito.ArgumentMatchers.any())).thenReturn(true);
        when(persistence.isSelected(anyString(), org.mockito.ArgumentMatchers.any())).thenReturn(true);
        when(persistence.isEnabled(anyString(), org.mockito.ArgumentMatchers.any())).thenReturn(true);
        return new GroupCapabilityLifecycle(mock(GroupWriteApi.class), groups,
                mock(OrganizationBranchApi.class), new CapabilityProviderRegistry(provider), persistence);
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
    void legacyUpgradeRouteIsRetired() {
        assertThrows(ClassNotFoundException.class, () -> Class.forName(
                "com.posadvance.platform.group.internal.controller.GroupUpgradeController"));
    }
}
