package com.posadvance.platform.price.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;

import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.dto.StoreQueryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.price.api.PricingQueryApi;
import com.posadvance.platform.price.api.dto.management.BulkPriceAdjustmentRequest;
import com.posadvance.platform.price.internal.entity.MerchantProductBasePrice;
import com.posadvance.platform.price.internal.entity.ScheduledProductPricing;
import com.posadvance.platform.price.internal.enums.PricingMode;
import com.posadvance.platform.price.internal.enums.PricingStatus;
import com.posadvance.platform.price.internal.repository.MerchantProductBasePriceRepository;
import com.posadvance.platform.price.internal.repository.ScheduledProductPricingRepository;
import com.posadvance.platform.price.internal.repository.StoreProductBasePriceRepository;
import com.posadvance.platform.product.api.MerchantProductQueryApi;
import com.posadvance.platform.product.api.ProductCatalogQueryApi;

/**
 * Đợt 4 Commit 2b: ma trận WorkingContext, anti-enumeration,
 * NOT_CONFIGURED phân trang đúng total, bulk duplicate/nullsFirst,
 * EARLY_STOP đúng biên, EXPIRED tính động, overlap/expectedVersion,
 * audit, upsert một nguồn. Chưa chạy phía Muse (tests NOT_RUN),
 * Owner chạy: mvn -Dtest=PricingWorkingContextApiTest test
 */
class PricingWorkingContextApiTest {

    private static CurrentActorContext actor(String scope, String merchantId,
            String storeId, String groupId) {
        return new CurrentActorContext(scope, "sub-1", "member-1", merchantId,
                "OWNER", null, storeId, null, null, null, null, null,
                "https://auth.test/realms/BanHangSo", "ACTIVE", null, null,
                groupId, "working-1", "role-1");
    }

    private static OrganizationBranchApi branches() {
        OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
        when(branches.findActiveMerchantBranch("m1"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("g1", "m1", null)));
        when(branches.findActiveStoreBranch("s1"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("g1", "m1", "s1")));
        when(branches.findActiveMerchantIdsInGroup("g1")).thenReturn(List.of("m1"));
        return branches;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    @Test
    void contextMatrixGroupAndStoreReadOnlyMerchantWritable() {
        var branches = branches();
        var group = PricingWorkingContext.resolve(
                actor("GROUP", null, null, "g1"), "GROUP", "g1", branches);
        assertTrue(group.isGroup());
        assertEquals(HttpStatus.FORBIDDEN,
                assertThrows(BusinessException.class, group::requireWritable).getStatus());
        var store = PricingWorkingContext.resolve(
                actor("STORE", "m1", "s1", "g1"), "STORE", "s1", branches);
        assertTrue(store.isStore());
        assertEquals(HttpStatus.FORBIDDEN,
                assertThrows(BusinessException.class, store::requireWritable).getStatus());
        var merchant = PricingWorkingContext.resolve(
                actor("MERCHANT", "m1", null, "g1"), "MERCHANT", "m1", branches);
        merchant.requireWritable();
        assertEquals(null, merchant.disabledReason());
    }

    @Test
    void matrixStoreScopeMismatchIsNotApplicableNotInactive() throws Exception {
        MerchantProductQueryApi products = mock(MerchantProductQueryApi.class);
        MerchantQueryApi merchants = mock(MerchantQueryApi.class);
        CategoryQueryApi categories = mock(CategoryQueryApi.class);
        MerchantProductBasePriceRepository merchantBase =
                mock(MerchantProductBasePriceRepository.class);
        StoreProductBasePriceRepository storeBase =
                mock(StoreProductBasePriceRepository.class);
        CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
        when(actors.current()).thenReturn(actor("MERCHANT", "m1", null, "g1"));
        when(merchants.isStoreActive("m1", "s1")).thenReturn(true);
        when(merchants.isStoreActive("m1", "s2")).thenReturn(true);
        when(merchants.findStoreById("s1")).thenReturn(Optional.of(
                new StoreQueryDto("s1", "m1", "Điểm 1", "ACTIVE")));
        when(merchants.findStoreById("s2")).thenReturn(Optional.of(
                new StoreQueryDto("s2", "m1", "Điểm 2", "ACTIVE")));
        var product = new ProductSummaryDto(
                "p1", "m1", "s1", "c1", "Cà phê lon", "CF-LON", "LON",
                true, "ACTIVE", null, "GOODS", "VAT10");
        when(products.searchProductsForPricing(
                any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(
                        List.of(product), PageRequest.of(0, 20), 1));
        when(categories.getCategoryNames(any())).thenReturn(Map.of("c1", "Đồ uống"));
        when(merchantBase.findByMerchantIdAndMerchantProductIdIn(any(), any()))
                .thenReturn(List.of());
        when(storeBase.findByMerchantIdAndStoreIdInAndMerchantProductIdInAndStatus(
                any(), any(), any(), any())).thenReturn(List.of());
        PricingManagementService service = new PricingManagementService(
                products, merchants, categories, merchantBase, storeBase,
                null, null, null, actors);
        setField(service, "organizationBranches", branches());

        var page = service.getPriceMatrix(
                List.of("s1", "s2"), null, null, PageRequest.of(0, 20),
                null, "MERCHANT", "m1");

        var cells = page.getContent().get(0).storePrices();
        assertEquals("NOT_CONFIGURED", cells.get("s1").priceSource());
        assertNull(cells.get("s1").price());
        assertEquals("NOT_APPLICABLE", cells.get("s2").priceSource());
        assertNull(cells.get("s2").price());
        assertNull(cells.get("s2").status());
    }

    @Test
    void expectedVersionMissing400Mismatch409PriceZeroOk() {
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class,
                () -> PricingWriteSupport.requireExpectedVersion(null, 3L, "Giá")).getStatus());
        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class,
                () -> PricingWriteSupport.requireExpectedVersion(2L, 3L, "Giá")).getStatus());
        PricingWriteSupport.requireExpectedVersion(3L, 3L, "Giá");
        PricingWriteSupport.requireExpectedVersion(null, null, "Giá");
        PricingWriteSupport.requireManualPrice(BigDecimal.ZERO, PricingMode.MANUAL);
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class,
                () -> PricingWriteSupport.requireManualPrice(
                        new BigDecimal("-1"), PricingMode.MANUAL)).getStatus());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class,
                () -> PricingWriteSupport.requireManualPrice(
                        new BigDecimal("1.00001"), PricingMode.MANUAL)).getStatus());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class,
                () -> PricingWriteSupport.requireManualPrice(
                        BigDecimal.TEN, PricingMode.AUTO_FROM_COST)).getStatus());
    }

    @Test
    void expiredIsComputedNotStored() {
        Instant now = Instant.parse("2026-12-20T03:00:00Z");
        assertEquals("EXPIRED", PricingWriteSupport.displayStatus(
                PricingStatus.ACTIVE, now, now));
        assertEquals("ACTIVE", PricingWriteSupport.displayStatus(
                PricingStatus.ACTIVE, now.plusSeconds(60), now));
        assertEquals("DRAFT", PricingWriteSupport.displayStatus(
                PricingStatus.DRAFT, now.minusSeconds(60), now));
    }

    @Test
    void bulkDuplicate400AndNullsFirstOrder() {
        var duplicate = List.of(
                new BulkPriceAdjustmentRequest.BulkPriceItem(null, "p1", "LON", BigDecimal.TEN, null),
                new BulkPriceAdjustmentRequest.BulkPriceItem(null, "p1", "lon", BigDecimal.ONE, null));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> PricingManagementService.sortBulkItems(duplicate));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("DUPLICATE_BULK_KEY", ex.getErrorCode());

        var sorted = PricingManagementService.sortBulkItems(List.of(
                new BulkPriceAdjustmentRequest.BulkPriceItem("s2", "p1", "LON", BigDecimal.TEN, null),
                new BulkPriceAdjustmentRequest.BulkPriceItem(null, "p2", "LON", BigDecimal.TEN, null),
                new BulkPriceAdjustmentRequest.BulkPriceItem("s1", "p1", "THUNG", BigDecimal.TEN, null),
                new BulkPriceAdjustmentRequest.BulkPriceItem(null, "p1", "LON", BigDecimal.TEN, null)));
        assertEquals(List.of("p1", "p2", "p1", "p1"),
                sorted.stream().map(i -> i.key().productId()).toList());
        assertEquals(null, sorted.get(0).key().storeId());
        assertEquals("s1", sorted.get(2).key().storeId());
    }

    @Test
    void notConfiguredPagingTotalAndSliceCorrect() throws Exception {
        MerchantQueryApi merchants = mock(MerchantQueryApi.class);
        CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
        when(actors.current()).thenReturn(actor("MERCHANT", "m1", null, "g1"));
        MerchantProductBasePriceRepository merchantBase =
                mock(MerchantProductBasePriceRepository.class);
        StoreProductBasePriceRepository storeBase =
                mock(StoreProductBasePriceRepository.class);
        when(merchantBase.findActiveByProductIdsAndUnitCodes(any(), any(), any()))
                .thenReturn(List.of());
        PricingManagementService service = new PricingManagementService(
                null, merchants, null, merchantBase, storeBase, null, null, null, actors);

        List<ProductCatalogQueryApi.ProductUnitCandidate> candidates =
                java.util.stream.IntStream.rangeClosed(1, 7)
                        .mapToObj(i -> new ProductCatalogQueryApi.ProductUnitCandidate(
                                "p" + i, "m1", "SP " + i, "SKU" + i, null, null,
                                "LON", "Lon", true, "ACTIVE", "GOODS", true, "VAT10", 1L))
                        .toList();
        ProductCatalogQueryApi catalog = mock(ProductCatalogQueryApi.class);
        when(catalog.pageProductUnitCandidates(any())).thenAnswer(invocation -> {
            ProductCatalogQueryApi.ProductUnitCandidateQuery q = invocation.getArgument(0);
            int from = Math.min(candidates.size(), q.page() * q.size());
            int to = Math.min(candidates.size(), from + q.size());
            return new ProductCatalogQueryApi.PageResult<>(
                    candidates.subList(from, to), candidates.size(), q.page(), q.size());
        });
        PricingQueryApi pricing = mock(PricingQueryApi.class);
        when(pricing.resolveEffectivePrices(any(), any(), any(), any())).thenAnswer(invocation -> {
            java.util.Collection<PricingQueryApi.ProductUnitKey> keys = invocation.getArgument(2);
            Map<PricingQueryApi.ProductUnitKey, PricingQueryApi.EffectivePriceView> result =
                    new java.util.HashMap<>();
            for (var key : keys) {
                int index = Integer.parseInt(key.productId().substring(1));
                result.put(key, index % 2 == 1
                        ? new PricingQueryApi.EffectivePriceView(null, key.productId(),
                                key.unitCode(), true, null, BigDecimal.TEN, "VND", "MANUAL",
                                PricingQueryApi.AppliedTier.MERCHANT_BASE, "price-1",
                                null, null, 1L)
                        : PricingQueryApi.EffectivePriceView.notConfigured(
                                null, key.productId(), key.unitCode()));
            }
            return result;
        });
        ScheduledProductPricingRepository scheduled =
                mock(ScheduledProductPricingRepository.class);
        when(scheduled.findUpcomingByProductIdsAndUnitCodes(
                any(), any(), any(), any(), any(), any())).thenReturn(List.of());
        setField(service, "organizationBranches", branches());
        setField(service, "productCatalogQueryApi", catalog);
        setField(service, "pricingQueryApi", pricing);
        setField(service, "scheduledPricingRepository", scheduled);

        var page = service.getPricesByContext(null, null, null, "NOT_CONFIGURED",
                null, PageRequest.of(1, 2), "MERCHANT", "m1");
        assertEquals(3, page.getTotalElements());
        assertEquals(List.of("p6"),
                page.getContent().stream().map(r -> r.productId()).toList());
        assertFalse(page.getContent().get(0).configured());
        assertEquals("PRICE_NOT_CONFIGURED", page.getContent().get(0).displayStatus());
        assertTrue(page.getContent().get(0).editable());
    }

    @Test
    void groupWithoutChildEmptySiblingMerchant404() throws Exception {
        CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
        when(actors.current()).thenReturn(actor("GROUP", null, null, "g1"));
        PricingManagementService service = new PricingManagementService(
                null, mock(MerchantQueryApi.class), null,
                mock(MerchantProductBasePriceRepository.class),
                mock(StoreProductBasePriceRepository.class), null, null, null, actors);
        setField(service, "organizationBranches", branches());
        var empty = service.getPricesByContext(null, null, null, "ALL", null,
                PageRequest.of(0, 10), "GROUP", "g1");
        assertEquals(0, empty.getTotalElements());
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getPricesByContext("m2", null, null, "ALL", null,
                        PageRequest.of(0, 10), "GROUP", "g1"));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    private ScheduledPricingService scheduledService(
            ScheduledProductPricingRepository repo, PricingAuditWriter audit) throws Exception {
        MerchantProductQueryApi products = mock(MerchantProductQueryApi.class);
        when(products.getProductSummary("m1", "p1")).thenReturn(Optional.of(
                new ProductSummaryDto("p1", "m1", null, "c1", "Cà phê lon",
                        "CF-LON", "LON", Boolean.TRUE, "ACTIVE", null)));
        ScheduledPricingService service = new ScheduledPricingService(
                repo, products, null, mock(PriceHistoryService.class),
                mock(PricingTargetAccess.class));
        CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
        when(actors.current()).thenReturn(actor("MERCHANT", "m1", null, "g1"));
        setField(service, "actorProvider", actors);
        setField(service, "organizationBranches", branches());
        setField(service, "merchantQueryApi", mock(MerchantQueryApi.class));
        setField(service, "pricingUnitResolver", mock(PricingUnitResolver.class));
        setField(service, "pricingAuditWriter", audit);
        setField(service, "pricingWriteSupport", mock(PricingWriteSupport.class));
        return service;
    }

    private static ScheduledProductPricing schedule(Instant starts, Instant ends) {
        return ScheduledProductPricing.builder()
                .id("sch-1").merchantId("m1").merchantProductId("p1")
                .productId("p1").unitCode("LON").pricingMode(PricingMode.MANUAL)
                .baseSalePrice(new BigDecimal("100"))
                .startsAt(starts).endsAt(ends).status(PricingStatus.ACTIVE)
                .version(3L).build();
    }

    @Test
    void earlyStopRunningSetsEndsNowFutureKeepsEndsAndAudits() throws Exception {
        Instant now = Instant.now();
        ScheduledProductPricing running = schedule(now.minusSeconds(3600), now.plusSeconds(3600));
        ScheduledProductPricingRepository repo = mock(ScheduledProductPricingRepository.class);
        when(repo.findById("sch-1")).thenReturn(Optional.of(running));
        when(repo.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        PricingAuditWriter audit = mock(PricingAuditWriter.class);
        var response = scheduledService(repo, audit).earlyStopScheduledPricing(
                "sch-1", 3L, "dừng", "MERCHANT", "m1");
        assertEquals(PricingStatus.CANCELLED, response.getStatus());
        assertTrue(running.getEndsAt().isAfter(running.getStartsAt()));
        assertTrue(!running.getEndsAt().isAfter(Instant.now().plusSeconds(5)));
        verify(audit).record(eq("m1"), eq(null), eq("p1"), eq("LON"),
                eq("MERCHANT_SCHEDULED"), eq("EARLY_STOP"), eq("member-1"),
                eq(new BigDecimal("100")), eq(null), eq("VND"),
                any(Instant.class), any(Instant.class), eq("dừng"),
                eq("MERCHANT"), eq("m1"), eq(null));

        Instant futureStart = now.plusSeconds(3600);
        Instant futureEnd = now.plusSeconds(7200);
        ScheduledProductPricing future = schedule(futureStart, futureEnd);
        ScheduledProductPricingRepository repo2 = mock(ScheduledProductPricingRepository.class);
        when(repo2.findById("sch-1")).thenReturn(Optional.of(future));
        when(repo2.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        scheduledService(repo2, mock(PricingAuditWriter.class)).earlyStopScheduledPricing(
                "sch-1", 3L, null, "MERCHANT", "m1");
        assertEquals(futureEnd, future.getEndsAt());
        assertEquals(PricingStatus.CANCELLED, future.getStatus());
    }

    @Test
    void activateOverlap409WithConflictRange() throws Exception {
        Instant now = Instant.now();
        ScheduledProductPricing draft = schedule(now.plusSeconds(3600), now.plusSeconds(7200));
        draft.setStatus(PricingStatus.DRAFT);
        ScheduledProductPricing conflicting =
                schedule(now.plusSeconds(1800), now.plusSeconds(5400));
        conflicting.setId("sch-2");
        ScheduledProductPricingRepository repo = mock(ScheduledProductPricingRepository.class);
        when(repo.findById("sch-1")).thenReturn(Optional.of(draft));
        when(repo.findOverlappingActive(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of(conflicting));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> scheduledService(repo, mock(PricingAuditWriter.class))
                        .activateScheduledPricing("sch-1", 3L, null, "MERCHANT", "m1"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("PRICE_SCHEDULE_OVERLAP", ex.getErrorCode());
        assertEquals("sch-2", ex.getDetails().get("conflictingScheduleId"));
    }

    @Test
    void siblingSchedule404AntiEnumeration() throws Exception {
        ScheduledProductPricing foreign = schedule(Instant.now(), Instant.now().plusSeconds(60));
        foreign.setMerchantId("m2");
        ScheduledProductPricingRepository repo = mock(ScheduledProductPricingRepository.class);
        when(repo.findById("sch-1")).thenReturn(Optional.of(foreign));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> scheduledService(repo, mock(PricingAuditWriter.class))
                        .getScheduledPricingById("sch-1", null, "MERCHANT", "m1"));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void upsertSellingUnitPriceWritesSingleMerchantBaseSource() throws Exception {
        MerchantProductBasePriceRepository merchantBase =
                mock(MerchantProductBasePriceRepository.class);
        StoreProductBasePriceRepository storeBase =
                mock(StoreProductBasePriceRepository.class);
        when(merchantBase.findByMerchantIdAndProductIdAndUnitCode("m1", "p1", "THUNG"))
                .thenReturn(Optional.empty());
        when(merchantBase.saveAndFlush(any())).thenAnswer(invocation -> {
            MerchantProductBasePrice entity = invocation.getArgument(0);
            entity.setId("price-1");
            entity.setVersion(0L);
            return entity;
        });
        PricingBasePriceCommandApiImpl command = new PricingBasePriceCommandApiImpl(
                merchantBase, storeBase, mock(PricingWriteSupport.class));
        PricingAuditWriter audit = mock(PricingAuditWriter.class);
        setField(command, "pricingAuditWriter", audit);
        var result = command.upsertBasePrice("m1", null, "p1", "thung",
                new BigDecimal("220000"), "VND", "member-1", "MERCHANT", "m1", null);
        assertTrue(result.created());
        assertEquals("THUNG", result.unitCode());
        verify(merchantBase).saveAndFlush(any());
        verifyNoInteractions(storeBase);
        verify(audit).record(eq("m1"), eq(null), eq("p1"), eq("THUNG"),
                eq("MERCHANT_BASE"), eq("CREATE"), eq("member-1"),
                eq(null), eq(new BigDecimal("220000")), eq("VND"),
                eq((java.time.LocalDateTime) null), eq((java.time.LocalDateTime) null),
                eq(null), eq("MERCHANT"), eq("m1"), eq(null));
    }
}
