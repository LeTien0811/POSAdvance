package com.posadvance.platform.store.internal.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.activities.MerchantActivityQueryApi;
import com.posadvance.platform.merchant.api.dto.ActivitiesRequest;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.store.internal.repository.StoreBusinessActivitiesRepository;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** ARCH-01A FIX-01: Store activities must be a subset of ACTIVE Merchant activities. */
class StoreActivityServiceTest {
    private final StoreBusinessActivitiesRepository storeRepo = mock(StoreBusinessActivitiesRepository.class);
    private final MerchantActivityQueryApi catalog = mock(MerchantActivityQueryApi.class);
    private final MerchantStoreAssignmentApi bindings = mock(MerchantStoreAssignmentApi.class);
    private final MerchantQueryApi merchants = mock(MerchantQueryApi.class);
    private final StoreQueryApi stores = mock(StoreQueryApi.class);
    private final StoreActivityService service =
            new StoreActivityService(storeRepo, catalog, bindings, merchants, stores);

    @BeforeEach
    void setUp() {
        when(bindings.findActiveAssignmentByStoreId("store-1")).thenReturn(Optional.of(
                new MerchantStoreAssignmentApi.Binding("bind-1", "merchant-1", "store-1", 1L)));
        when(catalog.existingIds(any())).thenReturn(Set.of("A1", "A2", "A3"));
        when(catalog.activeAssignedIds("merchant-1")).thenReturn(Set.of("A1", "A2"));
        when(storeRepo.findActivitiesIdByStoreId("store-1")).thenReturn(List.of());
    }

    private ActivitiesRequest req(String id, boolean primary) {
        return new ActivitiesRequest(id, primary);
    }

    @Test
    void validSubsetAccepted() {
        assertTrue(service.matchStoreWithActivities(List.of(req("A1", true)), "store-1"));
    }

    @Test
    void allMerchantActivitiesAccepted() {
        assertTrue(service.matchStoreWithActivities(List.of(req("A1", true), req("A2", false)), "store-1"));
    }

    @Test
    void existingActivityOutsideMerchantScopeRejected() {
        assertThrows(BusinessException.class,
                () -> service.matchStoreWithActivities(List.of(req("A3", true)), "store-1"));
    }

    @Test
    void unknownActivityRejected() {
        when(catalog.existingIds(any())).thenReturn(Set.of());
        assertThrows(BusinessException.class,
                () -> service.matchStoreWithActivities(List.of(req("UNKNOWN", true)), "store-1"));
    }

    @Test
    void missingBindingRejected() {
        when(bindings.findActiveAssignmentByStoreId("store-x")).thenReturn(Optional.empty());
        assertThrows(BusinessException.class,
                () -> service.matchStoreWithActivities(List.of(req("A1", true)), "store-x"));
    }

    @Test
    void duplicateIdsRejected() {
        assertThrows(BusinessException.class,
                () -> service.matchStoreWithActivities(List.of(req("A1", true), req(" A1 ", false)), "store-1"));
    }

    @Test
    void inactiveMerchantRejected() {
        org.mockito.Mockito.doThrow(new BusinessException("MERCHANT_INACTIVE",
                org.springframework.http.HttpStatus.FORBIDDEN)).when(merchants).lockActiveMerchant("merchant-1");
        assertThrows(BusinessException.class,
                () -> service.matchStoreWithActivities(List.of(req("A1", true)), "store-1"));
    }

    @Test
    void inactiveStoreRejected() {
        org.mockito.Mockito.doThrow(new BusinessException("STORE_INACTIVE",
                org.springframework.http.HttpStatus.FORBIDDEN)).when(stores).lockActiveStore("store-1");
        assertThrows(BusinessException.class,
                () -> service.matchStoreWithActivities(List.of(req("A1", true)), "store-1"));
    }

    @Test
    void inactiveActivityOutsideActiveScopeRejected() {
        // A2 assigned to Merchant but catalog INACTIVE -> absent from activeAssignedIds.
        when(catalog.activeAssignedIds("merchant-1")).thenReturn(Set.of("A1"));
        assertThrows(BusinessException.class,
                () -> service.matchStoreWithActivities(List.of(req("A2", true)), "store-1"));
    }

    @Test
    void multiplePrimaryRejected() {
        assertThrows(BusinessException.class,
                () -> service.matchStoreWithActivities(List.of(req("A1", true), req("A2", true)), "store-1"));
    }
}
