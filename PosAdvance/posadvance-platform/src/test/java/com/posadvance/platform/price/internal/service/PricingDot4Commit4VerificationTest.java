package com.posadvance.platform.price.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

import com.posadvance.platform.catalog.api.dto.PriceQuoteResponse;
import com.posadvance.platform.catalog.api.enums.PriceSource;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.price.api.PricingQueryApi;
import com.posadvance.platform.price.api.PricingQueryApi.ProductUnitKey;
import com.posadvance.platform.price.api.dto.management.BulkPriceAdjustmentRequest;
import com.posadvance.platform.price.api.dto.request.ScheduledPricingRequest;
import com.posadvance.platform.price.internal.entity.ScheduledProductPricing;
import com.posadvance.platform.price.internal.enums.PricingMode;
import com.posadvance.platform.price.internal.enums.PricingStatus;
import com.posadvance.platform.price.internal.repository.MerchantProductBasePriceRepository;
import com.posadvance.platform.price.internal.repository.PromotionItemRepository;
import com.posadvance.platform.price.internal.repository.PromotionRepository;
import com.posadvance.platform.price.internal.repository.PromotionStoreRepository;
import com.posadvance.platform.price.internal.repository.ScheduledProductPricingRepository;
import com.posadvance.platform.price.internal.repository.StoreProductBasePriceRepository;
import com.posadvance.platform.price.internal.repository.SystemProductBasePriceRepository;

/**
 * Đợt 4 Commit 4: bổ sung kiểm chứng Mục 8 còn thiếu sau Commit
 * 1/2a/2b/3 — không fallback System base, zero N+1 lô 50 khóa, biên
 * nửa mở/EXPIRED/EARLY_STOP ở mức predicate, bulk giới hạn 100 +
 * thứ tự khóa xác định chống deadlock, flush exclusion map 409
 * không 500, lịch đang chạy cấm sửa tại chỗ, DRAFT chồng được,
 * Order frozen không giải lại giá sống và từ chối nguồn SYSTEM_BASE.
 * Unit/mock, chưa chạy phía Muse (tests NOT_RUN), Owner chạy:
 * mvn -Dtest=PricingDot4Commit4VerificationTest test
 */
class PricingDot4Commit4VerificationTest {

    private static final Instant AT = Instant.parse("2026-12-20T03:00:00Z");

    private static void setField(Object target, String name, Object value)
            throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    @Test
    void allFourTiersEmptyIsNotConfiguredAndNoSystemFallback() {
        MerchantProductBasePriceRepository merchantBase =
                mock(MerchantProductBasePriceRepository.class);
        StoreProductBasePriceRepository storeBase =
                mock(StoreProductBasePriceRepository.class);
        ScheduledProductPricingRepository scheduled =
                mock(ScheduledProductPricingRepository.class);
        when(merchantBase.findActiveByProductIdsAndUnitCodes(any(), any(), any()))
                .thenReturn(List.of());
        when(storeBase.findActiveByStoreIdsAndProductIdsAndUnitCodes(
                any(), any(), any(), any())).thenReturn(List.of());
        when(scheduled.findActiveStoreScheduled(any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of());
        when(scheduled.findActiveMerchantScheduled(any(), any(), any(), any(), any()))
                .thenReturn(List.of());
        PricingQueryApiImpl api =
                new PricingQueryApiImpl(merchantBase, storeBase, scheduled);
        ProductUnitKey key = new ProductUnitKey("p1", "LON");
        var view = api.resolveEffectivePrices("m1", "s1", List.of(key), AT).get(key);
        // Cả 4 tầng trống: PRICE_NOT_CONFIGURED, không giá 0, không
        // tầng System (ADR-PRICING-004).
        assertFalse(view.configured());
        assertEquals("PRICE_NOT_CONFIGURED", view.reason());
        assertNull(view.price());
        assertNull(view.appliedTier());
        // Cấu trúc: engine giải giá không giữ repository System base,
        // nên không đường fallback nào tồn tại trong contract mới.
        assertTrue(Arrays.stream(PricingQueryApiImpl.class.getDeclaredFields())
                .noneMatch(f -> f.getType() == SystemProductBasePriceRepository.class));
        assertEquals(4, PricingQueryApi.AppliedTier.values().length);
    }

    @Test
    void fiftyKeysResolveWithFixedQueryCountPerTier() {
        MerchantProductBasePriceRepository merchantBase =
                mock(MerchantProductBasePriceRepository.class);
        StoreProductBasePriceRepository storeBase =
                mock(StoreProductBasePriceRepository.class);
        ScheduledProductPricingRepository scheduled =
                mock(ScheduledProductPricingRepository.class);
        when(merchantBase.findActiveByProductIdsAndUnitCodes(any(), any(), any()))
                .thenReturn(List.of());
        when(storeBase.findActiveByStoreIdsAndProductIdsAndUnitCodes(
                any(), any(), any(), any())).thenReturn(List.of());
        when(scheduled.findActiveStoreScheduled(any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of());
        when(scheduled.findActiveMerchantScheduled(any(), any(), any(), any(), any()))
                .thenReturn(List.of());
        PricingQueryApiImpl api =
                new PricingQueryApiImpl(merchantBase, storeBase, scheduled);
        List<ProductUnitKey> keys = new ArrayList<>();
        for (int i = 1; i <= 50; i++) {
            keys.add(new ProductUnitKey("p" + i, i % 2 == 0 ? "THUNG" : "LON"));
        }
        var views = api.resolveEffectivePrices("m1", "s1", keys, AT);
        assertEquals(50, views.size());
        // Zero N+1: đúng một query mỗi tầng bất kể 50 khóa.
        verify(scheduled, times(1))
                .findActiveStoreScheduled(any(), any(), any(), any(), any(), any());
        verify(storeBase, times(1))
                .findActiveByStoreIdsAndProductIdsAndUnitCodes(any(), any(), any(), any());
        verify(scheduled, times(1))
                .findActiveMerchantScheduled(any(), any(), any(), any(), any());
        verify(merchantBase, times(1))
                .findActiveByProductIdsAndUnitCodes(any(), any(), any());
        // Guard null cũng không bắn IN rỗng.
        assertTrue(api.resolveEffectivePricesForStores("m1", null, keys, AT).isEmpty());
        assertTrue(api.resolveEffectivePricesForStores("m1", List.of("s1"), null, AT)
                .isEmpty());
    }

    @Test
    void halfOpenRunningAndExpiredBoundaries() {
        Instant starts = AT;
        Instant ends = AT.plusSeconds(3600);
        ScheduledProductPricing schedule = ScheduledProductPricing.builder()
                .id("sch-1").merchantId("m1").merchantProductId("p1")
                .productId("p1").unitCode("LON").pricingMode(PricingMode.MANUAL)
                .baseSalePrice(new BigDecimal("100"))
                .startsAt(starts).endsAt(ends).status(PricingStatus.ACTIVE)
                .version(1L).build();
        // [startsAt, endsAt): tại startsAt đang chạy, tại endsAt hết.
        assertFalse(PricingWriteSupport.isRunning(schedule, starts.minusSeconds(1)));
        assertTrue(PricingWriteSupport.isRunning(schedule, starts));
        assertTrue(PricingWriteSupport.isRunning(schedule, ends.minusSeconds(1)));
        assertFalse(PricingWriteSupport.isRunning(schedule, ends));
        // Lịch liền kề [T2,T3) bắt đầu đúng lúc lịch trước kết thúc.
        ScheduledProductPricing adjacent = ScheduledProductPricing.builder()
                .id("sch-2").merchantId("m1").merchantProductId("p1")
                .productId("p1").unitCode("LON").pricingMode(PricingMode.MANUAL)
                .baseSalePrice(new BigDecimal("110"))
                .startsAt(ends).endsAt(ends.plusSeconds(3600))
                .status(PricingStatus.ACTIVE).version(1L).build();
        assertTrue(PricingWriteSupport.isRunning(adjacent, ends));
        // EXPIRED tính động tại đúng endsAt, DRAFT không bao giờ EXPIRED.
        assertEquals("ACTIVE", PricingWriteSupport.displayStatus(
                PricingStatus.ACTIVE, ends, ends.minusSeconds(1)));
        assertEquals("EXPIRED", PricingWriteSupport.displayStatus(
                PricingStatus.ACTIVE, ends, ends));
        assertEquals("DRAFT", PricingWriteSupport.displayStatus(
                PricingStatus.DRAFT, ends, ends.plusSeconds(60)));
        assertEquals("CANCELLED", PricingWriteSupport.displayStatus(
                PricingStatus.CANCELLED, ends, ends.plusSeconds(60)));
    }

    @Test
    void bulkLimitEmptyNegativeAndDeterministicLockOrder() {
        List<BulkPriceAdjustmentRequest.BulkPriceItem> tooMany = new ArrayList<>();
        for (int i = 1; i <= 101; i++) {
            tooMany.add(new BulkPriceAdjustmentRequest.BulkPriceItem(
                    null, "p" + i, "LON", BigDecimal.TEN, null));
        }
        BusinessException limit = assertThrows(BusinessException.class,
                () -> PricingManagementService.sortBulkItems(tooMany));
        assertEquals(HttpStatus.BAD_REQUEST, limit.getStatus());
        assertEquals("BULK_LIMIT_EXCEEDED", limit.getErrorCode());
        assertEquals("BULK_ITEMS_REQUIRED", assertThrows(BusinessException.class,
                () -> PricingManagementService.sortBulkItems(List.of()))
                .getErrorCode());
        // Giá âm trong lô bị chặn trước khi ghi bất kỳ cặp nào.
        assertThrows(BusinessException.class,
                () -> PricingManagementService.sortBulkItems(List.of(
                        new BulkPriceAdjustmentRequest.BulkPriceItem(
                                null, "p1", "LON", new BigDecimal("-1"), null))));
        // Cùng cặp ở cấp Chuỗi và cấp Điểm không phải trùng khóa.
        var mixed = PricingManagementService.sortBulkItems(List.of(
                new BulkPriceAdjustmentRequest.BulkPriceItem(
                        "s1", "p1", "LON", BigDecimal.TEN, null),
                new BulkPriceAdjustmentRequest.BulkPriceItem(
                        null, "p1", "LON", BigDecimal.TEN, null)));
        assertEquals(2, mixed.size());
        assertNull(mixed.get(0).key().storeId());
        // Hai lô gửi ngược thứ tự vẫn khóa cùng một thứ tự tăng dần
        // (store nullsFirst -> product -> unit): không deadlock AB-BA.
        var forward = PricingManagementService.sortBulkItems(List.of(
                new BulkPriceAdjustmentRequest.BulkPriceItem(
                        "s2", "p1", "LON", BigDecimal.TEN, null),
                new BulkPriceAdjustmentRequest.BulkPriceItem(
                        null, "p2", "THUNG", BigDecimal.TEN, null),
                new BulkPriceAdjustmentRequest.BulkPriceItem(
                        "s1", "p1", "LON", BigDecimal.TEN, null),
                new BulkPriceAdjustmentRequest.BulkPriceItem(
                        null, "p1", "LON", BigDecimal.TEN, null)));
        var reversedInput = new ArrayList<>(List.of(
                new BulkPriceAdjustmentRequest.BulkPriceItem(
                        null, "p1", "LON", BigDecimal.TEN, null),
                new BulkPriceAdjustmentRequest.BulkPriceItem(
                        "s1", "p1", "LON", BigDecimal.TEN, null),
                new BulkPriceAdjustmentRequest.BulkPriceItem(
                        null, "p2", "THUNG", BigDecimal.TEN, null),
                new BulkPriceAdjustmentRequest.BulkPriceItem(
                        "s2", "p1", "LON", BigDecimal.TEN, null)));
        var backward = PricingManagementService.sortBulkItems(reversedInput);
        assertEquals(
                forward.stream().map(i -> i.key().toString()).toList(),
                backward.stream().map(i -> i.key().toString()).toList());
    }

    @Test
    void flushExclusionMapsTo409AndCreateVersionRules() {
        BusinessException overlap = PricingWriteSupport.mapFlushConflict(
                new DataIntegrityViolationException("exclusion"), true,
                AT, AT.plusSeconds(3600));
        assertEquals(HttpStatus.CONFLICT, overlap.getStatus());
        assertEquals("PRICE_SCHEDULE_OVERLAP", overlap.getErrorCode());
        BusinessException duplicate = PricingWriteSupport.mapFlushConflict(
                new DataIntegrityViolationException("unique"), false, null, null);
        assertEquals(HttpStatus.CONFLICT, duplicate.getStatus());
        assertEquals("PRICE_DUPLICATE_KEY", duplicate.getErrorCode());
        // Tạo mới: expectedVersion vắng/0 hợp lệ, khác 0 là 409.
        PricingWriteSupport.requireExpectedVersion(null, null, "Giá");
        PricingWriteSupport.requireExpectedVersion(0L, null, "Giá");
        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class,
                () -> PricingWriteSupport.requireExpectedVersion(7L, null, "Giá"))
                .getStatus());
    }

    private ScheduledPricingService scheduledService(
            ScheduledProductPricingRepository repo) throws Exception {
        ScheduledPricingService service = new ScheduledPricingService(
                repo, null, null, mock(PriceHistoryService.class),
                mock(PricingTargetAccess.class));
        CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
        when(actors.current()).thenReturn(new CurrentActorContext(
                "MERCHANT", "sub-1", "member-1", "m1", "OWNER", null, null,
                null, null, null, null, null,
                "https://auth.test/realms/BanHangSo", "ACTIVE", null, null,
                "g1", "working-1", "role-1"));
        OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
        when(branches.findActiveMerchantBranch("m1")).thenReturn(Optional.of(
                new OrganizationBranchApi.Branch("g1", "m1", null)));
        when(branches.findActiveStoreBranch("s1")).thenReturn(Optional.of(
                new OrganizationBranchApi.Branch("g1", "m1", "s1")));
        setField(service, "actorProvider", actors);
        setField(service, "organizationBranches", branches);
        setField(service, "merchantQueryApi", mock(MerchantQueryApi.class));
        setField(service, "pricingUnitResolver", mock(PricingUnitResolver.class));
        setField(service, "pricingAuditWriter", mock(PricingAuditWriter.class));
        setField(service, "pricingWriteSupport", mock(PricingWriteSupport.class));
        return service;
    }

    @Test
    void runningScheduleCannotBeEditedInPlace() throws Exception {
        Instant now = Instant.now();
        ScheduledProductPricing running = ScheduledProductPricing.builder()
                .id("sch-1").merchantId("m1").merchantProductId("p1")
                .productId("p1").unitCode("LON").pricingMode(PricingMode.MANUAL)
                .baseSalePrice(new BigDecimal("100"))
                .startsAt(now.minusSeconds(3600)).endsAt(now.plusSeconds(3600))
                .status(PricingStatus.ACTIVE).version(3L).build();
        ScheduledProductPricingRepository repo =
                mock(ScheduledProductPricingRepository.class);
        when(repo.findById("sch-1")).thenReturn(Optional.of(running));
        ScheduledPricingRequest request = ScheduledPricingRequest.builder()
                .productId("p1").unitCode("LON")
                .baseSalePrice(new BigDecimal("90"))
                .startsAt(running.startsAtLocal()).endsAt(running.endsAtLocal())
                .status(PricingStatus.ACTIVE).expectedVersion(3L).build();
        BusinessException ex = assertThrows(BusinessException.class,
                () -> scheduledService(repo).updateScheduledPricing(
                        "sch-1", request, "MERCHANT", "m1", true));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("PRICE_SCHEDULE_RUNNING", ex.getErrorCode());
        // Giá gốc không bị sửa tại chỗ.
        assertEquals(new BigDecimal("100"), running.getBaseSalePrice());
    }

    @Test
    void draftScheduleMayOverlapActiveSchedule() throws Exception {
        // Tạo DRAFT chồng lịch ACTIVE: không kiểm tra overlap, chỉ
        // kích hoạt DRAFT -> ACTIVE mới bị 409 (đã có test 2b).
        ScheduledProductPricingRepository repo =
                mock(ScheduledProductPricingRepository.class);
        when(repo.saveAndFlush(any())).thenAnswer(invocation -> {
            ScheduledProductPricing entity = invocation.getArgument(0);
            entity.setId("sch-draft");
            entity.setVersion(0L);
            return entity;
        });
        ScheduledPricingService service = scheduledService(repo);
        // productApi() cần provider: dựng qua field productApiProvider.
        var productApi = mock(
                com.posadvance.platform.product.api.ProductApi.class);
        var summary = new com.posadvance.platform.catalog.api.dto.ProductSummaryDto(
                "p1", "m1", null, "c1", "Cà phê lon", "CF-LON", "LON",
                Boolean.TRUE, "ACTIVE", null);
        when(productApi.getProductSummary("m1", "p1"))
                .thenReturn(Optional.of(summary));
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<
                com.posadvance.platform.product.api.ProductApi> provider =
                mock(org.springframework.beans.factory.ObjectProvider.class);
        when(provider.getIfUnique()).thenReturn(productApi);
        setField(service, "productApiProvider", provider);
        PricingUnitResolver resolver = mock(PricingUnitResolver.class);
        when(resolver.resolveUnitCode(any(), any(), any(), any()))
                .thenReturn("LON");
        setField(service, "pricingUnitResolver", resolver);

        LocalDateTime starts = LocalDateTime.now().plusDays(1);
        ScheduledPricingRequest request = ScheduledPricingRequest.builder()
                .productId("p1").unitCode("LON")
                .baseSalePrice(new BigDecimal("9000"))
                .startsAt(starts).endsAt(starts.plusDays(1))
                .status(PricingStatus.DRAFT).build();
        var response = service.createScheduledPricing(request, "MERCHANT", "m1");
        assertEquals(PricingStatus.DRAFT, response.getStatus());
        verify(repo, times(0)).findOverlappingActive(
                any(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void frozenQuoteKeepsBasePriceAndRejectsSystemBaseSource() {
        PromotionRepository promotions = mock(PromotionRepository.class);
        when(promotions.findActivePromotions(any(), any())).thenReturn(List.of());
        PriceCalculationService service = new PriceCalculationService(
                mock(ScheduledProductPricingRepository.class),
                mock(StoreProductBasePriceRepository.class),
                mock(MerchantProductBasePriceRepository.class),
                mock(SystemProductBasePriceRepository.class),
                promotions,
                mock(PromotionStoreRepository.class),
                mock(PromotionItemRepository.class),
                null);
        PriceQuoteResponse frozen = PriceQuoteResponse.builder()
                .merchantId("m1").storeId("s1").merchantProductId("p1")
                .quantity(new BigDecimal("2"))
                .baseUnitPrice(new BigDecimal("15000"))
                .currencyCode("VND").priceSource(PriceSource.MERCHANT_BASE)
                .sourcePriceId("mb-LON").priceVersion(3L).build();
        // Frozen: giá gốc snapshot giữ nguyên, Promotion áp sau (ở đây
        // không có chương trình), không giải lại giá sống.
        PriceQuoteResponse reevaluated =
                service.reevaluateFrozen(frozen, new BigDecimal("2"));
        assertEquals(new BigDecimal("15000"), reevaluated.getBaseUnitPrice());
        assertEquals(new BigDecimal("30000.00"), reevaluated.getLineTotal());
        assertEquals(PriceSource.MERCHANT_BASE, reevaluated.getPriceSource());
        // Giá 0 frozen (hàng tặng) hợp lệ.
        frozen.setBaseUnitPrice(BigDecimal.ZERO);
        assertEquals(0, BigDecimal.ZERO.compareTo(
                service.reevaluateFrozen(frozen, BigDecimal.ONE)
                        .getBaseUnitPrice()));
        // Nguồn SYSTEM_BASE không được tham gia bán (ADR-PRICING-004).
        frozen.setBaseUnitPrice(new BigDecimal("15000"));
        frozen.setPriceSource(PriceSource.SYSTEM_BASE);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.reevaluateFrozen(frozen, BigDecimal.ONE));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    }
}
