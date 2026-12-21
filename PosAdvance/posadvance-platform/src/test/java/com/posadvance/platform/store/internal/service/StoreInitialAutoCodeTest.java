package com.posadvance.platform.store.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.membership.api.working.MemberWorkingBootstrapApi;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import com.posadvance.platform.merchant.api.dto.MerchantStatus;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.store.api.dto.InventoryTrackingMode;
import com.posadvance.platform.store.api.dto.StoreAuditApi;
import com.posadvance.platform.store.api.dto.StoreCreateRequest;
import com.posadvance.platform.store.internal.entity.Store;
import com.posadvance.platform.store.internal.entity.StoreConfiguration;
import com.posadvance.platform.store.internal.repository.StoreConfigurationRepository;
import com.posadvance.platform.store.internal.entity.StoreRepository;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Kiểm chứng tự sinh mã Store ST-XXXXXXXX an toàn va chạm khi tạo điểm kinh doanh đầu tiên. */
class StoreInitialAutoCodeTest {

    @AfterEach
    void clearTx() {
        TransactionSynchronizationManager.clear();
    }

    @Test
    @SuppressWarnings("unchecked")
    void generatesCollisionSafeStoreCodeAndDefaultTypeWhenOmittedOnInitialStore() {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        var merchants = mock(MerchantQueryApi.class);
        var bindings = mock(MerchantStoreAssignmentApi.class);
        var access = mock(WorkspaceAccessApi.class);
        var stores = mock(StoreRepository.class);
        var configs = mock(StoreConfigurationRepository.class);
        var audit = mock(StoreAuditApi.class);
        var em = mock(EntityManager.class);
        ObjectProvider<MemberWorkingBootstrapApi> bootstrapProvider = mock(ObjectProvider.class);
        var bootstrap = mock(MemberWorkingBootstrapApi.class);
        when(bootstrapProvider.getObject()).thenReturn(bootstrap);

        when(bootstrap.requireBootstrapOwner("m-1", "w-1")).thenReturn(new WorkingContextView(
                "w-1", "mem-1", "g-1", "GROUP", "GROUP_OWNER", "role-1",
                LocalDate.of(2026, 12, 14), null, "Asia/Ho_Chi_Minh", "WORKING", 1L));
        when(bindings.findActiveAssignmentsForMerchant("m-1")).thenReturn(List.of());
        // Lần đầu mô phỏng va chạm mã trong DB, lần 2 không va chạm
        when(stores.existsByStoreCodeIgnoreCase(anyString())).thenReturn(true, false);
        when(stores.saveAndFlush(any(Store.class))).thenAnswer(inv -> inv.getArgument(0));
        when(configs.saveAndFlush(any(StoreConfiguration.class))).thenAnswer(inv -> inv.getArgument(0));
        when(bindings.createInitialAssignment(anyString(), anyString(), anyString()))
                .thenReturn(new MerchantStoreAssignmentApi.Binding("b-1", "m-1", "s-1", 1L));

        var service = new StoreWriteApiImpl(merchants, bindings, access, stores, configs, audit, em, bootstrapProvider, null, null, null);
        var req = StoreCreateRequest.builder()
                .storeName("Tạp Hóa Minh Anh")
                .storeCode(null)
                .storeAddress(null)
                .storePhone(null)
                .storeType(null)
                .timeZoneId("Asia/Ho_Chi_Minh")
                .inventoryTrackingMode(InventoryTrackingMode.TRACKED)
                .build();

        var summary = service.createInitialStore(req, "m-1", "w-1");

        verify(stores, atLeast(2)).existsByStoreCodeIgnoreCase(anyString());
        var captor = org.mockito.ArgumentCaptor.forClass(Store.class);
        verify(stores).saveAndFlush(captor.capture());
        Store saved = captor.getValue();
        assertTrue(saved.getStoreCode().matches("^ST-[A-Z2-9]{8}$"), "Generated code: " + saved.getStoreCode());
        assertEquals("PHYSICAL_STORE", summary.storeType());
        assertEquals("Tạp Hóa Minh Anh", summary.storeName());
        assertNull(summary.storeAddress());
        assertNull(summary.storePhone());
    }

    @Test
    @SuppressWarnings("unchecked")
    void concurrentInitialStoreCreationsGenerateUniqueCodesWithoutCollisions() throws Exception {
        int threads = 8;
        int roundsPerThread = 3;
        int total = threads * roundsPerThread;
        Set<String> issuedCodes = ConcurrentHashMap.newKeySet();
        Map<String, String> codesByStoreId = new ConcurrentHashMap<>();

        var merchants = mock(MerchantQueryApi.class);
        var bindings = mock(MerchantStoreAssignmentApi.class);
        var access = mock(WorkspaceAccessApi.class);
        var stores = mock(StoreRepository.class);
        var configs = mock(StoreConfigurationRepository.class);
        var audit = mock(StoreAuditApi.class);
        var em = mock(EntityManager.class);
        ObjectProvider<MemberWorkingBootstrapApi> bootstrapProvider = mock(ObjectProvider.class);
        var bootstrap = mock(MemberWorkingBootstrapApi.class);
        when(bootstrapProvider.getObject()).thenReturn(bootstrap);

        when(bootstrap.requireBootstrapOwner(anyString(), anyString())).thenAnswer(inv -> {
            String merchantId = inv.getArgument(0);
            String assignmentId = inv.getArgument(1);
            return new WorkingContextView(
                    assignmentId, "mem-" + merchantId, "g-1", "GROUP", "GROUP_OWNER", "role-1",
                    LocalDate.of(2026, 12, 14), null, "Asia/Ho_Chi_Minh", "WORKING", 1L);
        });
        when(bindings.findActiveAssignmentsForMerchant(anyString())).thenReturn(List.of());
        when(stores.existsByStoreCodeIgnoreCase(anyString()))
                .thenAnswer(inv -> issuedCodes.contains(((String) inv.getArgument(0)).toUpperCase()));
        when(stores.saveAndFlush(any(Store.class))).thenAnswer(inv -> {
            Store store = inv.getArgument(0);
            if (!issuedCodes.add(store.getStoreCode().toUpperCase())) {
                throw new IllegalStateException("Duplicate concurrent store code: " + store.getStoreCode());
            }
            codesByStoreId.put(store.getStoreId(), store.getStoreCode());
            return store;
        });
        when(configs.saveAndFlush(any(StoreConfiguration.class))).thenAnswer(inv -> inv.getArgument(0));
        when(bindings.createInitialAssignment(anyString(), anyString(), anyString()))
                .thenAnswer(inv -> new MerchantStoreAssignmentApi.Binding(
                        "b-" + inv.getArgument(1), inv.getArgument(0), inv.getArgument(1), 1L));

        var service = new StoreWriteApiImpl(merchants, bindings, access, stores, configs, audit, em, bootstrapProvider, null, null, null);
        var pool = Executors.newFixedThreadPool(threads);
        var ready = new CountDownLatch(threads);
        var start = new CountDownLatch(1);
        try {
            List<Callable<List<String>>> callables = new java.util.ArrayList<>();
            for (int t = 0; t < threads; t++) {
                final int tid = t;
                callables.add(() -> {
                    ready.countDown();
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    List<String> codes = new java.util.ArrayList<>();
                    for (int r = 0; r < roundsPerThread; r++) {
                        TransactionSynchronizationManager.initSynchronization();
                        TransactionSynchronizationManager.setActualTransactionActive(true);
                        try {
                            String mId = "m-" + tid + "-" + r;
                            String wId = "w-" + tid + "-" + r;
                            var req = StoreCreateRequest.builder()
                                    .storeName("Store Concurrent " + tid + "-" + r)
                                    .timeZoneId("Asia/Ho_Chi_Minh")
                                    .inventoryTrackingMode(InventoryTrackingMode.TRACKED)
                                    .build();
                            var created = service.createInitialStore(req, mId, wId);
                            codes.add(codesByStoreId.get(created.storeId()));
                        } finally {
                            TransactionSynchronizationManager.clear();
                        }
                    }
                    return codes;
                });
            }

            List<Future<List<String>>> futures = new java.util.ArrayList<>();
            for (var c : callables) {
                futures.add(pool.submit(c));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();

            Set<String> collected = new HashSet<>();
            for (var f : futures) {
                for (String code : f.get(15, TimeUnit.SECONDS)) {
                    assertTrue(code.matches("^ST-[A-Z2-9]{8}$"), "Unexpected format: " + code);
                    assertTrue(collected.add(code), "Duplicate code across threads: " + code);
                }
            }
            assertEquals(total, collected.size());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void concurrentInitialStoreCreationsSurviveAttemptExhaustionFallback() throws Exception {
        int threads = 8;
        var merchants = mock(MerchantQueryApi.class);
        var bindings = mock(MerchantStoreAssignmentApi.class);
        var access = mock(WorkspaceAccessApi.class);
        var stores = mock(StoreRepository.class);
        var configs = mock(StoreConfigurationRepository.class);
        var audit = mock(StoreAuditApi.class);
        var em = mock(EntityManager.class);
        ObjectProvider<MemberWorkingBootstrapApi> bootstrapProvider = mock(ObjectProvider.class);
        var bootstrap = mock(MemberWorkingBootstrapApi.class);
        when(bootstrapProvider.getObject()).thenReturn(bootstrap);

        when(bootstrap.requireBootstrapOwner(anyString(), anyString())).thenAnswer(inv -> new WorkingContextView(
                inv.getArgument(1), "mem-fallback", "g-1", "GROUP", "GROUP_OWNER", "role-1",
                LocalDate.of(2026, 12, 14), null, "Asia/Ho_Chi_Minh", "WORKING", 1L));
        when(bindings.findActiveAssignmentsForMerchant(anyString())).thenReturn(List.of());
        // Mô phỏng toàn bộ 16 lần thử 8 ký tự đều trùng -> phải fallback UUID 10 ký tự an toàn
        Map<String, String> fallbackByStoreId = new ConcurrentHashMap<>();
        when(stores.existsByStoreCodeIgnoreCase(anyString())).thenReturn(true);
        when(stores.saveAndFlush(any(Store.class))).thenAnswer(inv -> {
            Store store = inv.getArgument(0);
            fallbackByStoreId.put(store.getStoreId(), store.getStoreCode());
            return store;
        });
        when(configs.saveAndFlush(any(StoreConfiguration.class))).thenAnswer(inv -> inv.getArgument(0));
        when(bindings.createInitialAssignment(anyString(), anyString(), anyString()))
                .thenReturn(new MerchantStoreAssignmentApi.Binding("b-fb", "m-fb", "s-fb", 1L));

        var service = new StoreWriteApiImpl(merchants, bindings, access, stores, configs, audit, em, bootstrapProvider, null, null, null);
        var pool = Executors.newFixedThreadPool(threads);
        var start = new CountDownLatch(1);
        try {
            List<Future<String>> futures = new java.util.ArrayList<>();
            for (int t = 0; t < threads; t++) {
                final int tid = t;
                futures.add(pool.submit(() -> {
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    TransactionSynchronizationManager.initSynchronization();
                    TransactionSynchronizationManager.setActualTransactionActive(true);
                    try {
                        var created = service.createInitialStore(
                                StoreCreateRequest.builder()
                                        .storeName("Fallback Store " + tid)
                                        .timeZoneId("Asia/Ho_Chi_Minh")
                                        .build(),
                                "m-fb-" + tid, "w-fb-" + tid);
                        return fallbackByStoreId.get(created.storeId());
                    } finally {
                        TransactionSynchronizationManager.clear();
                    }
                }));
            }
            start.countDown();
            Set<String> fallbackCodes = Collections.synchronizedSet(new HashSet<>());
            for (var f : futures) {
                String code = f.get(15, TimeUnit.SECONDS);
                assertTrue(code.matches("^ST-[A-F0-9]{10}$"), "Unexpected fallback format: " + code);
                assertTrue(fallbackCodes.add(code), "Duplicate fallback code: " + code);
            }
            assertEquals(threads, fallbackCodes.size());
        } finally {
            pool.shutdownNow();
        }
    }
}
