package com.posadvance.platform.price.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;

import com.posadvance.platform.catalog.api.dto.EffectiveProductPriceDto;
import com.posadvance.platform.catalog.api.enums.PriceSource;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.price.api.PricingQueryApi;
import com.posadvance.platform.price.api.PricingQueryApi.AppliedTier;
import com.posadvance.platform.price.api.PricingQueryApi.ProductUnitKey;
import com.posadvance.platform.price.api.PricingQueryApi.StoreProductUnitKey;
import com.posadvance.platform.price.internal.entity.MerchantProductBasePrice;
import com.posadvance.platform.price.internal.entity.ScheduledProductPricing;
import com.posadvance.platform.price.internal.entity.StoreProductBasePrice;
import com.posadvance.platform.price.internal.enums.PricingMode;
import com.posadvance.platform.price.internal.enums.PricingStatus;
import com.posadvance.platform.price.internal.repository.MerchantProductBasePriceRepository;
import com.posadvance.platform.price.internal.repository.ScheduledProductPricingRepository;
import com.posadvance.platform.price.internal.repository.StoreProductBasePriceRepository;

/**
 * Đợt 4 Commit 2a: PricingQueryApi bốn tầng nửa mở, fail-closed
 * Multi-UOM, giá 0, guard rỗng, ForStores kèm tầng Chuỗi, ma trận.
 * Mock repository (query JPQL kiểm qua annotation); chưa chạy phía
 * Muse (tests NOT_RUN), Owner chạy:
 * mvn -Dtest=PricingQueryApiImplTest test
 */
class PricingQueryApiImplTest {

    private static final Instant AT = Instant.parse("2026-12-20T03:00:00Z");
    private static final ProductUnitKey LON = new ProductUnitKey("p1", "LON");
    private static final ProductUnitKey THUNG = new ProductUnitKey("p1", "THUNG");

    private final MerchantProductBasePriceRepository merchantBase =
            mock(MerchantProductBasePriceRepository.class);
    private final StoreProductBasePriceRepository storeBase =
            mock(StoreProductBasePriceRepository.class);
    private final ScheduledProductPricingRepository scheduled =
            mock(ScheduledProductPricingRepository.class);
    private final PricingQueryApiImpl api =
            new PricingQueryApiImpl(merchantBase, storeBase, scheduled);

    @BeforeEach
    void emptyTiers() {
        when(merchantBase.findActiveByProductIdsAndUnitCodes(any(), any(), any()))
                .thenReturn(List.of());
        when(merchantBase.findActiveByProductIds(any(), any())).thenReturn(List.of());
        when(storeBase.findActiveByStoreIdsAndProductIdsAndUnitCodes(any(), any(), any(), any()))
                .thenReturn(List.of());
        when(storeBase.findActiveByStoreIdsAndProductIds(any(), any(), any()))
                .thenReturn(List.of());
        when(scheduled.findActiveStoreScheduled(any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of());
        when(scheduled.findActiveStoreScheduledAllUnits(any(), any(), any(), any(), any()))
                .thenReturn(List.of());
        when(scheduled.findActiveMerchantScheduled(any(), any(), any(), any(), any()))
                .thenReturn(List.of());
        when(scheduled.findActiveMerchantScheduledAllUnits(any(), any(), any(), any(), any()))
                .thenReturn(List.of());
    }

    private MerchantProductBasePrice merchantPrice(String unit, String price) {
        return MerchantProductBasePrice.builder()
                .id("mb-" + unit).merchantId("m1").merchantProductId("p1")
                .productId("p1").unitCode(unit)
                .baseSalePrice(new BigDecimal(price)).currencyCode("VND")
                .pricingMode(PricingMode.MANUAL).status("ACTIVE").version(1L)
                .build();
    }

    private StoreProductBasePrice storePrice(String store, String unit, String price) {
        return StoreProductBasePrice.builder()
                .id("sb-" + store + "-" + unit).merchantId("m1").storeId(store)
                .merchantProductId("p1").productId("p1").unitCode(unit)
                .baseSalePrice(new BigDecimal(price)).currencyCode("VND")
                .status("ACTIVE").version(2L).build();
    }

    private ScheduledProductPricing schedule(String store, String unit, String price,
                                             Instant starts, Instant ends) {
        return ScheduledProductPricing.builder()
                .id("sch-" + store + "-" + unit).merchantId("m1").storeId(store)
                .merchantProductId("p1").productId("p1").unitCode(unit)
                .pricingMode(PricingMode.MANUAL)
                .baseSalePrice(new BigDecimal(price))
                .startsAt(starts).endsAt(ends)
                .status(PricingStatus.ACTIVE).version(3L).build();
    }

    @Test
    void fourTierPrecedenceStoreScheduledWinsThenFallsThrough() {
        when(scheduled.findActiveStoreScheduled(eq("m1"), any(), any(), any(), eq(AT), any()))
                .thenReturn(List.of(schedule("s1", "LON", "9000",
                        AT.minusSeconds(3600), AT.plusSeconds(3600))));
        when(storeBase.findActiveByStoreIdsAndProductIdsAndUnitCodes(
                eq("m1"), any(), any(), any()))
                .thenReturn(List.of(storePrice("s1", "LON", "10000")));
        when(scheduled.findActiveMerchantScheduled(eq("m1"), any(), any(), eq(AT), any()))
                .thenReturn(List.of(schedule(null, "LON", "11000",
                        AT.minusSeconds(3600), AT.plusSeconds(3600))));
        when(merchantBase.findActiveByProductIdsAndUnitCodes(eq("m1"), any(), any()))
                .thenReturn(List.of(merchantPrice("LON", "12000")));

        var view = api.resolveEffectivePrices("m1", "s1", List.of(LON), AT).get(LON);
        assertTrue(view.configured());
        assertEquals(AppliedTier.STORE_SCHEDULED, view.appliedTier());
        assertEquals(new BigDecimal("9000"), view.price());
        assertEquals(AT.minusSeconds(3600), view.startsAt());
        assertEquals(AT.plusSeconds(3600), view.endsAt());

        // Hết lịch Điểm: rơi xuống STORE_BASE, không nhảy tầng.
        when(scheduled.findActiveStoreScheduled(eq("m1"), any(), any(), any(), eq(AT), any()))
                .thenReturn(List.of());
        view = api.resolveEffectivePrices("m1", "s1", List.of(LON), AT).get(LON);
        assertEquals(AppliedTier.STORE_BASE, view.appliedTier());
        assertEquals(new BigDecimal("10000"), view.price());

        // Giải cấp Chuỗi (storeId null): MERCHANT_SCHEDULED thắng base.
        view = api.resolveEffectivePrices("m1", null, List.of(LON), AT).get(LON);
        assertEquals(AppliedTier.MERCHANT_SCHEDULED, view.appliedTier());
        assertNull(view.storeId());

        when(scheduled.findActiveMerchantScheduled(eq("m1"), any(), any(), eq(AT), any()))
                .thenReturn(List.of());
        view = api.resolveEffectivePrices("m1", null, List.of(LON), AT).get(LON);
        assertEquals(AppliedTier.MERCHANT_BASE, view.appliedTier());
        assertEquals(new BigDecimal("12000"), view.price());
    }

    @Test
    void halfOpenBoundaryAndAdjacentSchedulesInQuery() throws Exception {
        // Nửa mở [startsAt, endsAt) nằm trong JPQL cả tz lẫn legacy:
        // atTime == startsAt ăn lịch, atTime == endsAt hết hiệu lực,
        // lịch liền kề [T1,T2) + [T2,T3) không chồng nhau.
        String jpql = ScheduledProductPricingRepository.class
                .getMethod("findActiveMerchantScheduled", String.class,
                        Collection.class, Collection.class, Instant.class,
                        LocalDateTime.class)
                .getAnnotation(Query.class).value();
        assertTrue(jpql.contains("s.startsAt <= :atTime AND :atTime < s.endsAt"), jpql);
        assertTrue(jpql.contains("s.startsAtLegacy <= :atLocal AND :atLocal < s.endsAtLegacy"), jpql);
        String overlap = ScheduledProductPricingRepository.class
                .getMethod("findOverlappingActive", String.class, String.class,
                        String.class, String.class, Instant.class, Instant.class,
                        LocalDateTime.class, LocalDateTime.class, String.class)
                .getAnnotation(Query.class).value();
        assertTrue(overlap.contains("s.startsAt < :endsAt AND :startsAt < s.endsAt"), overlap);
    }

    @Test
    void lonConfiguredThungNotConfiguredNoInferenceAndZeroPrice() {
        when(merchantBase.findActiveByProductIdsAndUnitCodes(eq("m1"), any(), any()))
                .thenReturn(List.of(merchantPrice("LON", "0")));
        var views = api.resolveEffectivePrices("m1", "s1", List.of(LON, THUNG), AT);
        // Giá 0 đã cấu hình phân biệt rạch ròi với chưa cấu hình.
        assertTrue(views.get(LON).configured());
        assertEquals(0, BigDecimal.ZERO.compareTo(views.get(LON).price()));
        assertNull(views.get(LON).reason());
        // Thùng không suy từ Lon, không nhân hệ số, không trả 0.
        assertFalse(views.get(THUNG).configured());
        assertEquals("PRICE_NOT_CONFIGURED", views.get(THUNG).reason());
        assertNull(views.get(THUNG).price());
        assertNull(views.get(THUNG).appliedTier());
    }

    @Test
    void emptyGuardsNeverQuery() {
        assertTrue(api.resolveEffectivePrices("m1", "s1", List.of(), AT).isEmpty());
        assertTrue(api.resolveEffectivePrices("m1", "s1", null, AT).isEmpty());
        assertTrue(api.resolveEffectivePricesForStores("m1", List.of(), List.of(LON), AT)
                .isEmpty());
        assertTrue(api.resolveEffectivePricesForStores("m1", List.of("s1"), List.of(), AT)
                .isEmpty());
        assertTrue(api.resolveStoreProductPriceMatrix("m1", "s1", List.of(), AT).isEmpty());
        verifyNoInteractions(merchantBase, storeBase, scheduled);
    }

    @Test
    void forStoresIncludesMerchantTierWithFixedQueryCount() {
        when(storeBase.findActiveByStoreIdsAndProductIdsAndUnitCodes(
                eq("m1"), any(), any(), any()))
                .thenReturn(List.of(storePrice("s1", "LON", "10000")));
        when(merchantBase.findActiveByProductIdsAndUnitCodes(eq("m1"), any(), any()))
                .thenReturn(List.of(merchantPrice("LON", "12000")));

        var views = api.resolveEffectivePricesForStores(
                "m1", List.of("s1", "s2"), List.of(LON, THUNG), AT);
        // Tầng Chuỗi storeId=null kèm từng Điểm, đủ mọi khóa.
        assertEquals(6, views.size());
        var merchantTier = views.get(new StoreProductUnitKey(null, "p1", "LON"));
        assertEquals(AppliedTier.MERCHANT_BASE, merchantTier.appliedTier());
        assertEquals(new BigDecimal("12000"), merchantTier.price());
        assertEquals(AppliedTier.STORE_BASE,
                views.get(new StoreProductUnitKey("s1", "p1", "LON")).appliedTier());
        // Điểm không có giá riêng rơi về tầng Chuỗi.
        assertEquals(new BigDecimal("12000"),
                views.get(new StoreProductUnitKey("s2", "p1", "LON")).price());
        assertFalse(views.get(new StoreProductUnitKey("s1", "p1", "THUNG")).configured());
        // Số query cố định theo tầng, không theo số Điểm/khóa.
        verify(scheduled, times(1)).findActiveStoreScheduled(any(), any(), any(), any(), any(), any());
        verify(storeBase, times(1)).findActiveByStoreIdsAndProductIdsAndUnitCodes(any(), any(), any(), any());
        verify(scheduled, times(1)).findActiveMerchantScheduled(any(), any(), any(), any(), any());
        verify(merchantBase, times(1)).findActiveByProductIdsAndUnitCodes(any(), any(), any());
    }

    @Test
    void matrixUnionsConfiguredUnitsAndKeepsEmptyProduct() {
        when(storeBase.findActiveByStoreIdsAndProductIds(eq("m1"), any(), any()))
                .thenReturn(List.of(storePrice("s1", "THUNG", "220000")));
        when(merchantBase.findActiveByProductIds(eq("m1"), any()))
                .thenReturn(List.of(merchantPrice("LON", "10000"),
                        merchantPrice("THUNG", "240000")));

        Map<String, List<PricingQueryApi.EffectivePriceView>> matrix =
                api.resolveStoreProductPriceMatrix("m1", "s1", List.of("p1", "p2"), AT);
        assertEquals(2, matrix.get("p1").size());
        assertEquals("LON", matrix.get("p1").get(0).unitCode());
        assertEquals(AppliedTier.MERCHANT_BASE, matrix.get("p1").get(0).appliedTier());
        assertEquals("THUNG", matrix.get("p1").get(1).unitCode());
        assertEquals(AppliedTier.STORE_BASE, matrix.get("p1").get(1).appliedTier());
        assertTrue(matrix.get("p2").isEmpty());
    }

    @Test
    void canonicalRowWinsLegacyNullProductRowWithoutDuplication() {
        MerchantProductBasePrice legacy = merchantPrice("LON", "9999");
        legacy.setId("mb-legacy");
        legacy.setProductId(null);
        when(merchantBase.findActiveByProductIdsAndUnitCodes(eq("m1"), any(), any()))
                .thenReturn(List.of(legacy, merchantPrice("LON", "12000")));
        var view = api.resolveEffectivePrices("m1", null, List.of(LON), AT).get(LON);
        assertEquals(new BigDecimal("12000"), view.price());
        assertEquals("mb-LON", view.priceRuleId());

        // Hai dòng canonical cùng khóa là dữ liệu bẩn: fail-closed.
        MerchantProductBasePrice duplicate = merchantPrice("LON", "13000");
        duplicate.setId("mb-dup");
        when(merchantBase.findActiveByProductIdsAndUnitCodes(eq("m1"), any(), any()))
                .thenReturn(List.of(merchantPrice("LON", "12000"), duplicate));
        assertThrows(BusinessException.class,
                () -> api.resolveEffectivePrices("m1", null, List.of(LON), AT));
    }

    @Test
    void scheduledEntitySyncsTzCanonicalAndLegacyColumns() {
        Instant starts = Instant.parse("2026-12-20T00:00:00Z");
        ScheduledProductPricing entity = ScheduledProductPricing.builder()
                .merchantId("m1").merchantProductId("p1").productId("p1")
                .unitCode("LON").startsAt(starts)
                .endsAt(starts.plusSeconds(86400))
                .status(PricingStatus.ACTIVE).build();
        entity.syncLegacyColumns();
        // Cột cũ NOT NULL là giờ tường Asia/Ho_Chi_Minh (UTC+7).
        assertEquals(LocalDateTime.of(2026, 12, 20, 7, 0), entity.getStartsAtLegacy());
        assertEquals(starts, entity.getStartsAt());

        // Dòng legacy thiếu tz: getter canonical suy từ cột cũ.
        ScheduledProductPricing legacy = new ScheduledProductPricing();
        legacy.setStartsAtLegacy(LocalDateTime.of(2026, 12, 20, 7, 0));
        assertEquals(starts, legacy.getStartsAt());
    }

    @Test
    void effectiveDtoAcceptsConfiguredZeroPrice() {
        var dto = EffectiveProductPriceDto.builder()
                .merchantProductId("p1").baseSalePrice(BigDecimal.ZERO)
                .effectivePrice(BigDecimal.ZERO).currencyCode("VND")
                .priceConfigured(true).priceSource(PriceSource.MERCHANT_BASE)
                .priceVersion(1L).sourcePriceId("mb-LON").hasPromotion(false)
                .build();
        assertTrue(dto.priceConfigured());
        assertEquals(0, BigDecimal.ZERO.compareTo(dto.effectivePrice()));
    }
}
