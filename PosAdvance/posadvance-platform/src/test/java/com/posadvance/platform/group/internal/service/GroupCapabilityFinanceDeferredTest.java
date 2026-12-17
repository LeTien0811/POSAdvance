package com.posadvance.platform.group.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.group.api.CapabilityOperations;
import com.posadvance.platform.group.api.CapabilityOperations.ReadinessScope;
import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.group.api.GroupSummary;
import com.posadvance.platform.group.api.GroupWriteApi;
import com.posadvance.platform.group.internal.repository.GroupCapabilityPersistence;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * QA-FIX-01 BLOCKER-01: kiểm thử trực tiếp configureForSetup() — revert patch
 * deferred FINANCE sẽ làm các test này fail. NOT_RUN (Maven bị chặn môi trường).
 */
class GroupCapabilityFinanceDeferredTest {
    private GroupWriteApi groupWriter;
    private GroupQueryApi groups;
    private OrganizationBranchApi branches;
    private CapabilityProviderRegistry registry;
    private GroupCapabilityPersistence persistence;
    private GroupCapabilityLifecycle lifecycle;

    @BeforeEach
    void setUp() {
        groupWriter = mock(GroupWriteApi.class);
        groups = mock(GroupQueryApi.class);
        branches = mock(OrganizationBranchApi.class);
        registry = mock(CapabilityProviderRegistry.class);
        persistence = mock(GroupCapabilityPersistence.class);
        when(groups.lockById("g1"))
                .thenReturn(new GroupSummary("g1", "G", "Asia/Ho_Chi_Minh", "ACTIVE", 1L));
        when(branches.findActiveStoreBranch("s1"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("g1", "m1", "s1")));
        lifecycle = new GroupCapabilityLifecycle(groupWriter, groups, branches, registry, persistence);
    }

    private CapabilityOperations provider(Capability capability, Set<ReadinessScope> scopes,
            BooleanSupplier ready) {
        return new CapabilityOperations() {
            @Override public Capability capability() { return capability; }
            @Override public Set<ReadinessScope> readinessScopes() { return scopes; }
            @Override public boolean readyUnderLock(String g, String m, String s) {
                return ready.getAsBoolean();
            }
            @Override public boolean canDeactivateUnderLock(String g) { return true; }
        };
    }

    private CapabilityOperations storeProvider(Capability capability, boolean ready) {
        return provider(capability, Set.of(ReadinessScope.STORE, ReadinessScope.MERCHANT), () -> ready);
    }

    private void register(CapabilityOperations... providers) {
        for (var provider : providers) {
            when(registry.requireProvider(provider.capability())).thenReturn(provider);
        }
    }

    @Test
    void financeNotReadyIsPersistedSelectedButNeverEnabled() {
        register(storeProvider(Capability.FINANCE, false));
        lifecycle.configureForSetup("g1", "mem1", "m1", "s1", Set.of(Capability.FINANCE));
        verify(persistence).select("g1", Capability.FINANCE, "mem1", true);
        verify(persistence, never()).setEnabled(eq("g1"), eq(Capability.FINANCE), any(), eq(true));
    }

    @Test
    void salesAndInventoryReadyActivateWhileFinanceDeferred() {
        register(storeProvider(Capability.FINANCE, false),
                storeProvider(Capability.SALES, true),
                storeProvider(Capability.INVENTORY, true));
        lifecycle.configureForSetup("g1", "mem1", "m1", "s1",
                Set.of(Capability.SALES, Capability.INVENTORY, Capability.FINANCE));
        verify(persistence).setEnabled("g1", Capability.SALES, "mem1", true);
        verify(persistence).setEnabled("g1", Capability.INVENTORY, "mem1", true);
        verify(persistence, never()).setEnabled(eq("g1"), eq(Capability.FINANCE), any(), eq(true));
    }

    @Test
    void financeReadyActivatesDuringSetup() {
        register(storeProvider(Capability.FINANCE, true));
        lifecycle.configureForSetup("g1", "mem1", "m1", "s1", Set.of(Capability.FINANCE));
        verify(persistence).select("g1", Capability.FINANCE, "mem1", true);
        verify(persistence).setEnabled("g1", Capability.FINANCE, "mem1", true);
    }

    @Test
    void missingProviderStillThrowsAndSelectsNothing() {
        when(registry.requireProvider(Capability.FINANCE)).thenThrow(
                new BusinessException("GROUP_CAPABILITY_PROVIDER_MISSING",
                        org.springframework.http.HttpStatus.CONFLICT));
        var ex = assertThrows(BusinessException.class, () -> lifecycle.configureForSetup(
                "g1", "mem1", "m1", "s1", Set.of(Capability.FINANCE)));
        assertEquals("GROUP_CAPABILITY_PROVIDER_MISSING", ex.getMessage());
        verify(persistence, never()).select(any(), any(), any(), eq(true));
    }

    @Test
    void unsupportedReadinessScopeStillThrowsForFinance() {
        register(provider(Capability.FINANCE, Set.of(ReadinessScope.GROUP), () -> false));
        var ex = assertThrows(BusinessException.class, () -> lifecycle.configureForSetup(
                "g1", "mem1", "m1", "s1", Set.of(Capability.FINANCE)));
        assertEquals("GROUP_CAPABILITY_NOT_READY", ex.getMessage());
        verify(persistence, never()).setEnabled(any(), any(), any(), eq(true));
    }

    @Test
    void salesNotReadyStillThrows() {
        register(storeProvider(Capability.SALES, false));
        var ex = assertThrows(BusinessException.class, () -> lifecycle.configureForSetup(
                "g1", "mem1", "m1", "s1", Set.of(Capability.SALES)));
        assertEquals("GROUP_CAPABILITY_NOT_READY", ex.getMessage());
    }

    @Test
    void inventoryNotReadyStillThrows() {
        register(storeProvider(Capability.INVENTORY, false));
        var ex = assertThrows(BusinessException.class, () -> lifecycle.configureForSetup(
                "g1", "mem1", "m1", "s1", Set.of(Capability.INVENTORY)));
        assertEquals("GROUP_CAPABILITY_NOT_READY", ex.getMessage());
    }

    @Test
    void providerExceptionIsNotSwallowed() {
        var failure = new IllegalStateException("provider down");
        register(provider(Capability.FINANCE,
                Set.of(ReadinessScope.STORE, ReadinessScope.MERCHANT),
                () -> { throw failure; }));
        var ex = assertThrows(IllegalStateException.class, () -> lifecycle.configureForSetup(
                "g1", "mem1", "m1", "s1", Set.of(Capability.FINANCE)));
        assertSame(failure, ex);
        verify(persistence, never()).setEnabled(any(), any(), any(), eq(true));
    }

    @Test
    void invalidOrganizationScopeFailsClosedBeforeSelection() {
        when(branches.findActiveStoreBranch("s1")).thenReturn(Optional.empty());
        var ex = assertThrows(BusinessException.class, () -> lifecycle.configureForSetup(
                "g1", "mem1", "m1", "s1", Set.of(Capability.FINANCE)));
        assertEquals("GROUP_CAPABILITY_SCOPE_INVALID", ex.getMessage());
        verify(persistence, never()).select(any(), any(), any(), eq(true));
    }

    @Test
    void deferredFinanceIsNotEffectiveAndOperationalCommandRejected() {
        register(storeProvider(Capability.FINANCE, false));
        when(persistence.selected("g1", Capability.FINANCE)).thenReturn(true);
        when(persistence.enabled("g1", Capability.FINANCE)).thenReturn(false);
        assertFalse(GroupCapabilityLifecycle.effective(true, false, false, true));
        var ex = assertThrows(BusinessException.class,
                () -> lifecycle.requireOperational("g1", "m1", "s1", Capability.FINANCE));
        assertEquals("GROUP_CAPABILITY_UNAVAILABLE", ex.getMessage());
    }

    @Test
    void activateAfterMoneyAccountReadyEnablesFinance() {
        register(storeProvider(Capability.FINANCE, true));
        when(persistence.selected("g1", Capability.FINANCE)).thenReturn(true);
        when(persistence.enabled("g1", Capability.FINANCE)).thenReturn(false);
        lifecycle.activate("g1", "m1", "s1", Capability.FINANCE, "mem1");
        verify(persistence).setEnabled("g1", Capability.FINANCE, "mem1", true);
        assertTrue(GroupCapabilityLifecycle.effective(true, true, true, true));
    }
}
