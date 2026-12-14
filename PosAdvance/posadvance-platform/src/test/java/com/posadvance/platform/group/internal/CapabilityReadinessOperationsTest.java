package com.posadvance.platform.group.internal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.posadvance.platform.finance.internal.money.FinanceCapabilityOperations;
import com.posadvance.platform.finance.internal.money.MoneyAccountRepository;
import com.posadvance.platform.finance.internal.money.ObligationRepository;
import com.posadvance.platform.finance.internal.money.ReconcileItemRepository;
import com.posadvance.platform.inventory.internal.InventoryCapabilityOperations;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.order.internal.SalesCapabilityOperations;
import com.posadvance.platform.order.internal.credit.OrderCreditObligationRepository;
import com.posadvance.platform.order.internal.servicequeue.ServiceTaskRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Kiểm chứng readiness của SALES / INVENTORY / FINANCE ở phạm vi Group, Merchant và Store:
 * SALES sẵn sàng khi Group/Merchant có Store ACTIVE; FINANCE chỉ sẵn sàng khi có MoneyAccount ACTIVE thật.
 */
class CapabilityReadinessOperationsTest {

    @Test
    void salesReadyAtGroupScopeWhenActiveStoreExistsUnderActiveMerchant() {
        var branches = mock(OrganizationBranchApi.class);
        var sales = new SalesCapabilityOperations(
                mock(OrderCreditObligationRepository.class),
                mock(ServiceTaskRepository.class),
                branches);

        when(branches.findActiveMerchantIdsInGroup("g-1")).thenReturn(List.of("m-1"));
        when(branches.findActiveStoreIdsInMerchant("m-1")).thenReturn(List.of("s-1"));
        assertTrue(sales.readyUnderLock("g-1", null, null));

        when(branches.findActiveStoreIdsInMerchant("m-1")).thenReturn(List.of());
        assertFalse(sales.readyUnderLock("g-1", null, null));
    }

    @Test
    void salesReadyAtMerchantAndStoreScopesFollowsActiveBranchHierarchy() {
        var branches = mock(OrganizationBranchApi.class);
        var sales = new SalesCapabilityOperations(
                mock(OrderCreditObligationRepository.class),
                mock(ServiceTaskRepository.class),
                branches);

        when(branches.findActiveMerchantBranch("m-1"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("g-1", "m-1", null)));
        when(branches.findActiveStoreIdsInMerchant("m-1")).thenReturn(List.of("s-1"));
        assertTrue(sales.readyUnderLock("g-1", "m-1", null));

        when(branches.findActiveStoreBranch("s-1"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("g-1", "m-1", "s-1")));
        assertTrue(sales.readyUnderLock("g-1", "m-1", "s-1"));
        assertFalse(sales.readyUnderLock("other-group", "m-1", "s-1"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void inventoryReadyAtGroupScopeWithoutMerchantRequiresActiveMerchantsWithoutDrift() {
        var branches = mock(OrganizationBranchApi.class);
        var merchants = mock(MerchantQueryApi.class);
        var em = mock(EntityManager.class);
        var query = mock(TypedQuery.class);
        when(em.createQuery(anyString(), eq(Long.class))).thenReturn(query);
        when(query.setParameter(anyString(), anyString())).thenReturn(query);
        when(query.getSingleResult()).thenReturn(0L);

        var inventory = new InventoryCapabilityOperations(branches, merchants, em);
        when(branches.findActiveMerchantIdsInGroup("g-1")).thenReturn(List.of("m-1"));
        assertTrue(inventory.readyUnderLock("g-1", null, null));

        // Fail-closed nếu truyền storeId rời rạc mà thiếu merchantId
        assertFalse(inventory.readyUnderLock("g-1", null, "s-1"));

        when(branches.findActiveMerchantIdsInGroup("g-empty")).thenReturn(List.of());
        assertFalse(inventory.readyUnderLock("g-empty", null, null));
    }

    @Test
    void financeRequiresRealActiveMoneyAccountNoFakeDefault() {
        var accounts = mock(MoneyAccountRepository.class);
        var branches = mock(OrganizationBranchApi.class);
        var finance = new FinanceCapabilityOperations(
                accounts, mock(ObligationRepository.class), mock(ReconcileItemRepository.class), branches);

        when(branches.findActiveMerchantIdsInGroup("g-1")).thenReturn(List.of("m-1"));
        when(accounts.existsByMerchantIdAndStatus("m-1", "ACTIVE")).thenReturn(false);
        assertFalse(finance.readyUnderLock("g-1", null, null));
        assertFalse(finance.readyUnderLock("g-1", "m-1", null));

        when(accounts.existsByMerchantIdAndStatus("m-1", "ACTIVE")).thenReturn(true);
        assertTrue(finance.readyUnderLock("g-1", null, null));
        assertTrue(finance.readyUnderLock("g-1", "m-1", null));
    }
}
