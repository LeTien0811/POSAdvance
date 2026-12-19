package com.posadvance.platform.price.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;

import com.posadvance.platform.catalog.api.enums.PromotionPricingMethod;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.dto.StoreQueryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.price.api.PricingQueryApi;
import com.posadvance.platform.price.api.dto.request.PromotionActionRequest;
import com.posadvance.platform.price.api.dto.request.PromotionItemRequest;
import com.posadvance.platform.price.api.dto.request.PromotionRequest;
import com.posadvance.platform.price.internal.entity.Promotion;
import com.posadvance.platform.price.internal.entity.PromotionItem;
import com.posadvance.platform.price.internal.entity.PromotionStore;
import com.posadvance.platform.price.internal.enums.PromotionConflictPolicy;
import com.posadvance.platform.price.internal.enums.PromotionScopeType;
import com.posadvance.platform.price.internal.enums.PromotionStatus;
import com.posadvance.platform.price.internal.repository.PromotionChangeAuditRepository;
import com.posadvance.platform.price.internal.repository.PromotionItemRepository;
import com.posadvance.platform.price.internal.repository.PromotionRepository;
import com.posadvance.platform.price.internal.repository.PromotionStoreRepository;

/**
 * Đợt 5 Commit 2b: ma trận WorkingContext GROUP/MERCHANT/STORE,
 * STACKING/BUY_X_GET_Y/unit_code 400, sửa PUBLISHED 409, cancel
 * thiếu reason 400, expectedVersion 400/409, publish trần 50%
 * (PERCENT_OFF, AMOUNT_OFF theo giá hiệu lực, PRICE_NOT_CONFIGURED,
 * ngoại lệ tập trung), clone DRAFT, audit, list lọc/phân trang.
 * Chưa chạy phía Muse (tests NOT_RUN), Owner chạy:
 * mvn -Dtest=PromotionDot5Commit2bApiTest test
 */
class PromotionDot5Commit2bApiTest {

    private PromotionRepository promotions;
    private PromotionStoreRepository stores;
    private PromotionItemRepository items;
    private PricingTargetAccess access;
    private PricingUnitResolver unitResolver;
    private CurrentActorContextProvider actors;
    private MerchantQueryApi merchants;
    private PricingQueryApi pricing;
    private PromotionAuditWriter auditWriter;
    private PromotionService service;

    private static CurrentActorContext actor(String scope, String merchantId,
            String storeId, String groupId) {
        return new CurrentActorContext(scope, "sub-1", "member-1", merchantId,
                "OWNER", null, storeId, null, null, null, null, null,
                "https://auth.test/realms/BanHangSo", "ACTIVE", null, null,
                groupId, "working-1", "role-1");
    }

    private static void setField(Object target, String name, Object value)
            throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    @BeforeEach
    void setUp() throws Exception {
        promotions = mock(PromotionRepository.class);
        stores = mock(PromotionStoreRepository.class);
        items = mock(PromotionItemRepository.class);
        access = mock(PricingTargetAccess.class);
        unitResolver = mock(PricingUnitResolver.class);
        actors = mock(CurrentActorContextProvider.class);
        merchants = mock(MerchantQueryApi.class);
        pricing = mock(PricingQueryApi.class);
        auditWriter = mock(PromotionAuditWriter.class);
        service = new PromotionService(promotions, stores, items, access, unitResolver);

        OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
        when(branches.findActiveMerchantBranch("m1")).thenReturn(
                Optional.of(new OrganizationBranchApi.Branch("g1", "m1", null)));
        when(branches.findActiveStoreBranch("s1")).thenReturn(
                Optional.of(new OrganizationBranchApi.Branch("g1", "m1", "s1")));
        when(branches.findActiveStoreBranch("s2")).thenReturn(
                Optional.of(new OrganizationBranchApi.Branch("g1", "m1", "s2")));
        when(branches.findActiveMerchantIdsInGroup("g1")).thenReturn(List.of("m1"));
        setField(service, "actorProvider", actors);
        setField(service, "organizationBranches", branches);
        setField(service, "merchantQueryApi", merchants);
        setField(service, "pricingQueryApi", pricing);
        setField(service, "promotionWriteSupport", mock(PromotionWriteSupport.class));
        setField(service, "promotionAuditWriter", auditWriter);
        setField(service, "promotionAuditRepository",
                mock(PromotionChangeAuditRepository.class));

        when(actors.current()).thenReturn(actor("MERCHANT", "m1", null, "g1"));
        when(merchants.isStoreActive("m1", "s1")).thenReturn(true);
        when(merchants.isStoreActive("m1", "s2")).thenReturn(true);
        when(merchants.findStoresByMerchantId("m1")).thenReturn(List.of(
                new StoreQueryDto("s1", "m1", "Điểm 1", "ACTIVE")));
        when(merchants.findStoresByIds(any())).thenReturn(Map.of(
                "s1", new StoreQueryDto("s1", "m1", "Điểm 1", "ACTIVE")));
        when(promotions.saveAndFlush(any())).thenAnswer(invocation -> {
            Promotion promotion = invocation.getArgument(0);
            if (promotion.getId() == null) {
                promotion.setId("promo-new");
            }
            if (promotion.getVersion() == null) {
                promotion.setVersion(0L);
            }
            return promotion;
        });
        when(items.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(stores.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(items.findByPromotionId(any())).thenReturn(List.of());
        when(stores.findByPromotionId(any())).thenReturn(List.of());
    }

    private static PromotionRequest request(PromotionPricingMethod method,
            String value, String unitCode) {
        return PromotionRequest.builder()
                .name("Khuyến mãi Lon")
                .scopeType(PromotionScopeType.MERCHANT)
                .startsAt(LocalDateTime.of(2026, 12, 20, 8, 0))
                .endsAt(LocalDateTime.of(2026, 12, 27, 8, 0))
                .conflictPolicy(PromotionConflictPolicy.BEST_PRICE)
                .priority(0)
                .items(List.of(PromotionItemRequest.builder()
                        .merchantProductId("p1")
                        .unitCode(unitCode)
                        .pricingMethod(method)
                        .value(new BigDecimal(value))
                        .minQuantity(BigDecimal.ONE)
                        .build()))
                .build();
    }

    private Promotion existing(PromotionStatus status) {
        Promotion promotion = Promotion.builder()
                .id("promo-1")
                .merchantId("m1")
                .name("Khuyến mãi Lon")
                .scopeType(PromotionScopeType.MERCHANT)
                .conflictPolicy(PromotionConflictPolicy.BEST_PRICE)
                .priority(0)
                .startsAt(Instant.parse("2026-12-20T01:00:00Z"))
                .endsAt(Instant.parse("2026-12-27T01:00:00Z"))
                .status(status)
                .version(3L)
                .budgetClaimedAmount(BigDecimal.ZERO)
                .build();
        when(promotions.findById("promo-1")).thenReturn(Optional.of(promotion));
        when(promotions.findByIdAndMerchantId("promo-1", "m1"))
                .thenReturn(Optional.of(promotion));
        when(promotions.lockByIdAndMerchantId("promo-1", "m1"))
                .thenReturn(Optional.of(promotion));
        return promotion;
    }

    private static PromotionItem item(PromotionPricingMethod method, String value) {
        return PromotionItem.builder()
                .id("item-1")
                .promotionId("promo-1")
                .merchantProductId("p1")
                .unitCode("LON")
                .pricingMethod(method)
                .value(new BigDecimal(value))
                .minQuantity(BigDecimal.ONE)
                .build();
    }

    private static PromotionActionRequest action(Long expectedVersion, String reason) {
        return PromotionActionRequest.builder()
                .expectedVersion(expectedVersion)
                .reason(reason)
                .build();
    }

    @Test
    void groupAndStoreWrite403GroupListEmptySibling404() {
        when(actors.current()).thenReturn(actor("GROUP", null, null, "g1"));
        BusinessException groupWrite = assertThrows(BusinessException.class,
                () -> service.createPromotion(
                        request(PromotionPricingMethod.PERCENT_OFF, "10", "LON"),
                        "GROUP", "g1"));
        assertEquals(HttpStatus.FORBIDDEN, groupWrite.getStatus());
        assertEquals("PROMOTION_CONTEXT_READ_ONLY", groupWrite.getErrorCode());
        var empty = service.searchPromotions(null, null, null, null, null, null,
                null, PageRequest.of(0, 10), "GROUP", "g1");
        assertEquals(0, empty.getTotalElements());
        BusinessException sibling = assertThrows(BusinessException.class,
                () -> service.searchPromotions(null, null, null, null, null, null,
                        "m2", PageRequest.of(0, 10), "GROUP", "g1"));
        assertEquals(HttpStatus.NOT_FOUND, sibling.getStatus());

        when(actors.current()).thenReturn(actor("STORE", "m1", "s1", "g1"));
        BusinessException storeWrite = assertThrows(BusinessException.class,
                () -> service.createPromotion(
                        request(PromotionPricingMethod.PERCENT_OFF, "10", "LON"),
                        "STORE", "s1"));
        assertEquals(HttpStatus.FORBIDDEN, storeWrite.getStatus());
    }

    @Test
    void siblingMerchantAndOtherStoreDetail404() {
        Promotion sibling = existing(PromotionStatus.DRAFT);
        sibling.setMerchantId("m2");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getPromotionById("promo-1", null, "MERCHANT", "m1"));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        assertEquals("PROMOTION_NOT_FOUND", ex.getErrorCode());

        Promotion storeScoped = existing(PromotionStatus.PUBLISHED);
        storeScoped.setScopeType(PromotionScopeType.STORE);
        when(stores.findByPromotionId("promo-1")).thenReturn(List.of(
                PromotionStore.builder().promotionId("promo-1")
                        .merchantId("m1").storeId("s2").build()));
        when(actors.current()).thenReturn(actor("STORE", "m1", "s1", "g1"));
        BusinessException otherStore = assertThrows(BusinessException.class,
                () -> service.getPromotionById("promo-1", null, "STORE", "s1"));
        assertEquals(HttpStatus.NOT_FOUND, otherStore.getStatus());
    }

    @Test
    void stackingBuyXUnitMissingPercentOverCapWrite400() {
        PromotionRequest stacking = request(PromotionPricingMethod.PERCENT_OFF, "10", "LON");
        stacking.setConflictPolicy(PromotionConflictPolicy.STACKING);
        BusinessException stackingEx = assertThrows(BusinessException.class,
                () -> service.createPromotion(stacking, "MERCHANT", "m1"));
        assertEquals(HttpStatus.BAD_REQUEST, stackingEx.getStatus());
        assertEquals("PROMOTION_STACKING_NOT_ALLOWED", stackingEx.getErrorCode());

        BusinessException buyX = assertThrows(BusinessException.class,
                () -> service.createPromotion(
                        request(PromotionPricingMethod.BUY_X_GET_Y, "1", "LON"),
                        "MERCHANT", "m1"));
        assertEquals("PROMOTION_METHOD_NOT_ALLOWED", buyX.getErrorCode());

        BusinessException unit = assertThrows(BusinessException.class,
                () -> service.createPromotion(
                        request(PromotionPricingMethod.PERCENT_OFF, "10", " "),
                        "MERCHANT", "m1"));
        assertEquals("PROMOTION_UNIT_REQUIRED", unit.getErrorCode());

        BusinessException percent = assertThrows(BusinessException.class,
                () -> service.createPromotion(
                        request(PromotionPricingMethod.PERCENT_OFF, "60", "LON"),
                        "MERCHANT", "m1"));
        assertEquals("PROMOTION_EXCEEDS_LEGAL_CAP", percent.getErrorCode());
    }

    @Test
    void createDraftAuditAndFlags() {
        when(items.findByPromotionId("promo-new")).thenReturn(List.of(
                item(PromotionPricingMethod.PERCENT_OFF, "10")));
        var response = service.createPromotion(
                request(PromotionPricingMethod.PERCENT_OFF, "10", "lon"),
                "MERCHANT", "m1");
        assertEquals(PromotionStatus.DRAFT, response.getStatus());
        assertEquals("LON", response.getItems().get(0).getUnitCode());
        assertTrue(response.isEditable());
        assertTrue(response.isPublishable());
        assertTrue(response.isCloneable());
        verify(auditWriter).record(eq("m1"), eq("promo-new"), eq("CREATE"),
                eq("member-1"), any(), eq(null), any(), any(), any());
    }

    @Test
    void updatePublished409ExpectedVersion400And409() {
        existing(PromotionStatus.PUBLISHED);
        PromotionRequest update = request(PromotionPricingMethod.PERCENT_OFF, "10", "LON");
        update.setExpectedVersion(3L);
        BusinessException published = assertThrows(BusinessException.class,
                () -> service.updatePromotion("promo-1", update, "MERCHANT", "m1"));
        assertEquals(HttpStatus.CONFLICT, published.getStatus());
        assertEquals("PROMOTION_NOT_DRAFT", published.getErrorCode());

        existing(PromotionStatus.DRAFT);
        PromotionRequest missing = request(PromotionPricingMethod.PERCENT_OFF, "10", "LON");
        BusinessException missingEx = assertThrows(BusinessException.class,
                () -> service.updatePromotion("promo-1", missing, "MERCHANT", "m1"));
        assertEquals(HttpStatus.BAD_REQUEST, missingEx.getStatus());
        assertEquals("PROMOTION_EXPECTED_VERSION_REQUIRED", missingEx.getErrorCode());

        PromotionRequest stale = request(PromotionPricingMethod.PERCENT_OFF, "10", "LON");
        stale.setExpectedVersion(2L);
        BusinessException staleEx = assertThrows(BusinessException.class,
                () -> service.updatePromotion("promo-1", stale, "MERCHANT", "m1"));
        assertEquals(HttpStatus.CONFLICT, staleEx.getStatus());
        assertEquals("PROMOTION_VERSION_CONFLICT", staleEx.getErrorCode());
    }

    @Test
    void cancelReasonRequiredAndCancelAudit() {
        existing(PromotionStatus.PUBLISHED);
        BusinessException missing = assertThrows(BusinessException.class,
                () -> service.cancelPromotion("promo-1", action(3L, "  "),
                        "MERCHANT", "m1"));
        assertEquals(HttpStatus.BAD_REQUEST, missing.getStatus());
        assertEquals("PROMOTION_REASON_REQUIRED", missing.getErrorCode());

        var response = service.cancelPromotion("promo-1",
                action(3L, "Dừng chương trình"), "MERCHANT", "m1");
        assertEquals(PromotionStatus.CANCELLED, response.getStatus());
        assertFalse(response.isCancellable());
        assertTrue(response.isCloneable());
        verify(auditWriter).record(eq("m1"), eq("promo-1"), eq("CANCEL"),
                eq("member-1"), any(), any(), any(), eq("Dừng chương trình"), any());
    }

    @Test
    void publishPercentOverCap400() {
        existing(PromotionStatus.DRAFT);
        when(items.findByPromotionId("promo-1")).thenReturn(List.of(
                item(PromotionPricingMethod.PERCENT_OFF, "60")));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.publishPromotion("promo-1", action(3L, null),
                        "MERCHANT", "m1"));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("PROMOTION_EXCEEDS_LEGAL_CAP", ex.getErrorCode());
    }

    @Test
    void publishAmountOverCapAndPriceNotConfigured400() {
        existing(PromotionStatus.DRAFT);
        when(items.findByPromotionId("promo-1")).thenReturn(List.of(
                item(PromotionPricingMethod.AMOUNT_OFF, "60000")));
        var merchantKey = new PricingQueryApi.StoreProductUnitKey(null, "p1", "LON");
        var storeKey = new PricingQueryApi.StoreProductUnitKey("s1", "p1", "LON");
        when(pricing.resolveEffectivePricesForStores(eq("m1"), any(), any(), any()))
                .thenReturn(Map.of(
                        merchantKey, configured(null, "100000"),
                        storeKey, configured("s1", "100000")));
        BusinessException overCap = assertThrows(BusinessException.class,
                () -> service.publishPromotion("promo-1", action(3L, null),
                        "MERCHANT", "m1"));
        assertEquals("PROMOTION_EXCEEDS_LEGAL_CAP", overCap.getErrorCode());

        when(pricing.resolveEffectivePricesForStores(eq("m1"), any(), any(), any()))
                .thenReturn(Map.of(
                        merchantKey, configured(null, "100000"),
                        storeKey, PricingQueryApi.EffectivePriceView
                                .notConfigured("s1", "p1", "LON")));
        BusinessException notConfigured = assertThrows(BusinessException.class,
                () -> service.publishPromotion("promo-1", action(3L, null),
                        "MERCHANT", "m1"));
        assertEquals(HttpStatus.BAD_REQUEST, notConfigured.getStatus());
        assertEquals("PROMOTION_EFFECTIVE_PRICE_REQUIRED",
                notConfigured.getErrorCode());
    }

    private static PricingQueryApi.EffectivePriceView configured(
            String storeId, String price) {
        return new PricingQueryApi.EffectivePriceView(storeId, "p1", "LON", true,
                null, new BigDecimal(price), "VND", "MANUAL",
                storeId == null ? PricingQueryApi.AppliedTier.MERCHANT_BASE
                        : PricingQueryApi.AppliedTier.STORE_BASE,
                "price-1", null, null, 1L);
    }

    @Test
    void publishConcentratedWithLegalReferencePassesAndAudit() {
        Promotion promotion = existing(PromotionStatus.DRAFT);
        promotion.setConcentratedProgram(true);
        promotion.setLegalReference("Quyết định chương trình tập trung 01/2026");
        when(items.findByPromotionId("promo-1")).thenReturn(List.of(
                item(PromotionPricingMethod.PERCENT_OFF, "80")));
        var response = service.publishPromotion("promo-1", action(3L, null),
                "MERCHANT", "m1");
        assertEquals(PromotionStatus.PUBLISHED, response.getStatus());
        assertFalse(response.isEditable());
        assertTrue(response.isCancellable());
        verify(auditWriter).record(eq("m1"), eq("promo-1"), eq("PUBLISH"),
                eq("member-1"), any(), any(), any(), eq(null), any());
    }

    @Test
    void clonePublishedCreatesDraftAndAudit() {
        Promotion source = existing(PromotionStatus.PUBLISHED);
        source.setBudgetAmount(new BigDecimal("1000000"));
        source.setBudgetClaimedAmount(new BigDecimal("400000"));
        when(items.findByPromotionId("promo-1")).thenReturn(List.of(
                item(PromotionPricingMethod.PERCENT_OFF, "10")));
        when(items.findByPromotionId("promo-new")).thenReturn(List.of(
                item(PromotionPricingMethod.PERCENT_OFF, "10")));
        var response = service.clonePromotion("promo-1", action(3L, "Đợt mới"),
                "MERCHANT", "m1");
        assertEquals("promo-new", response.getId());
        assertEquals(PromotionStatus.DRAFT, response.getStatus());
        assertEquals(0, BigDecimal.ZERO.compareTo(response.getBudgetClaimedAmount()));
        verify(auditWriter).record(eq("m1"), eq("promo-new"), eq("CLONE"),
                eq("member-1"), any(), any(), any(), eq("Đợt mới"), any());
    }

    @Test
    void deletePublished409DeleteDraftAudit() {
        existing(PromotionStatus.PUBLISHED);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.deleteDraftPromotion("promo-1", 3L, null,
                        "MERCHANT", "m1"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("PROMOTION_DELETE_NOT_ALLOWED", ex.getErrorCode());

        existing(PromotionStatus.DRAFT);
        var response = service.deleteDraftPromotion("promo-1", 3L, null,
                "MERCHANT", "m1");
        assertFalse(response.isEditable());
        verify(auditWriter).record(eq("m1"), eq("promo-1"), eq("DELETE_DRAFT"),
                eq("member-1"), any(), any(), eq(null), eq(null), any());
        verify(promotions).delete(any(Promotion.class));
    }

    @Test
    void listFiltersBeforePagingAndStoreVisibility() {
        Promotion promotion = existing(PromotionStatus.DRAFT);
        when(promotions.search(eq("m1"), eq(PromotionStatus.DRAFT),
                eq(PromotionScopeType.MERCHANT), eq("%_lon"), eq(null),
                eq(null), eq(null), any()))
                .thenReturn(new PageImpl<>(List.of(promotion),
                        PageRequest.of(0, 10), 1));
        when(stores.findByPromotionIdIn(any())).thenReturn(List.of());
        when(items.findByPromotionIdIn(any())).thenReturn(List.of(
                item(PromotionPricingMethod.PERCENT_OFF, "10")));
        var page = service.searchPromotions(PromotionStatus.DRAFT,
                PromotionScopeType.MERCHANT, "%_lon", null, null, null, null,
                PageRequest.of(0, 10), "MERCHANT", "m1");
        assertEquals(1, page.getTotalElements());
        assertTrue(page.getContent().get(0).isEditable());

        when(actors.current()).thenReturn(actor("STORE", "m1", "s1", "g1"));
        BusinessException otherStore = assertThrows(BusinessException.class,
                () -> service.searchPromotions(null, null, null, "s2", null, null,
                        null, PageRequest.of(0, 10), "STORE", "s1"));
        assertEquals(HttpStatus.NOT_FOUND, otherStore.getStatus());
    }

    // --- Commit 4 bổ sung Mục 7 (tests NOT_RUN): legalReference
    // thiếu, sửa DRAFT thành công, publish FIXED_PRICE vượt trần,
    // expectedVersion ở action, clone CANCELLED, GROUP thiếu Chuỗi. ---

    @Test
    void concentratedWithoutLegalReference400AndDraftUpdateSucceeds() {
        PromotionRequest concentrated = request(
                PromotionPricingMethod.PERCENT_OFF, "60", "LON");
        concentrated.setConcentratedProgram(true);
        concentrated.setLegalReference("  ");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createPromotion(concentrated, "MERCHANT", "m1"));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("PROMOTION_LEGAL_REFERENCE_REQUIRED", ex.getErrorCode());

        existing(PromotionStatus.DRAFT);
        when(items.findByPromotionId("promo-1")).thenReturn(List.of(
                item(PromotionPricingMethod.PERCENT_OFF, "10")));
        PromotionRequest update = request(
                PromotionPricingMethod.PERCENT_OFF, "15", "LON");
        update.setName("Khuyến mãi Lon đợt mới");
        update.setExpectedVersion(3L);
        var response = service.updatePromotion("promo-1", update,
                "MERCHANT", "m1");
        assertEquals(PromotionStatus.DRAFT, response.getStatus());
        assertEquals("Khuyến mãi Lon đợt mới", response.getName());
        assertTrue(response.isEditable());
        verify(auditWriter).record(eq("m1"), eq("promo-1"), eq("UPDATE"),
                eq("member-1"), any(), any(), any(), any(), any());
    }

    @Test
    void publishFixedPriceOverCap400AndActionExpectedVersionRequired() {
        existing(PromotionStatus.DRAFT);
        when(items.findByPromotionId("promo-1")).thenReturn(List.of(
                item(PromotionPricingMethod.FIXED_PRICE, "40000")));
        var merchantKey = new PricingQueryApi.StoreProductUnitKey(null, "p1", "LON");
        var storeKey = new PricingQueryApi.StoreProductUnitKey("s1", "p1", "LON");
        when(pricing.resolveEffectivePricesForStores(eq("m1"), any(), any(), any()))
                .thenReturn(Map.of(
                        merchantKey, configured(null, "100000"),
                        storeKey, configured("s1", "100000")));
        // Giá cố định 40.000 trên giá hiệu lực 100.000 là giảm 60%,
        // vượt trần 50% nên publish chặn như AMOUNT_OFF.
        BusinessException overCap = assertThrows(BusinessException.class,
                () -> service.publishPromotion("promo-1", action(3L, null),
                        "MERCHANT", "m1"));
        assertEquals(HttpStatus.BAD_REQUEST, overCap.getStatus());
        assertEquals("PROMOTION_EXCEEDS_LEGAL_CAP", overCap.getErrorCode());

        // expectedVersion bắt buộc ở mọi action, không chỉ update.
        BusinessException publishMissing = assertThrows(BusinessException.class,
                () -> service.publishPromotion("promo-1", action(null, null),
                        "MERCHANT", "m1"));
        assertEquals("PROMOTION_EXPECTED_VERSION_REQUIRED",
                publishMissing.getErrorCode());
        BusinessException cloneMissing = assertThrows(BusinessException.class,
                () -> service.clonePromotion("promo-1", action(null, null),
                        "MERCHANT", "m1"));
        assertEquals("PROMOTION_EXPECTED_VERSION_REQUIRED",
                cloneMissing.getErrorCode());
        BusinessException cancelStale = assertThrows(BusinessException.class,
                () -> service.cancelPromotion("promo-1",
                        action(2L, "Dừng chương trình"), "MERCHANT", "m1"));
        assertEquals(HttpStatus.CONFLICT, cancelStale.getStatus());
        assertEquals("PROMOTION_VERSION_CONFLICT", cancelStale.getErrorCode());
    }

    @Test
    void cloneCancelledCreatesDraftAndGroupDetailNeedsMerchant() {
        Promotion source = existing(PromotionStatus.CANCELLED);
        source.setBudgetAmount(new BigDecimal("1000000"));
        source.setBudgetClaimedAmount(new BigDecimal("900000"));
        when(items.findByPromotionId("promo-1")).thenReturn(List.of(
                item(PromotionPricingMethod.PERCENT_OFF, "10")));
        when(items.findByPromotionId("promo-new")).thenReturn(List.of(
                item(PromotionPricingMethod.PERCENT_OFF, "10")));
        var response = service.clonePromotion("promo-1",
                action(3L, "Chạy lại đợt sau"), "MERCHANT", "m1");
        assertEquals(PromotionStatus.DRAFT, response.getStatus());
        assertEquals(0, BigDecimal.ZERO.compareTo(response.getBudgetClaimedAmount()));
        assertTrue(response.isEditable());

        // Hệ Thống xem chi tiết mà chưa chọn Chuỗi con: 404 tường
        // minh, không đoán Chuỗi từ promotionId (chống enumeration).
        when(actors.current()).thenReturn(actor("GROUP", null, null, "g1"));
        BusinessException noMerchant = assertThrows(BusinessException.class,
                () -> service.getPromotionById("promo-1", null, "GROUP", "g1"));
        assertEquals(HttpStatus.NOT_FOUND, noMerchant.getStatus());
        assertEquals("PROMOTION_MERCHANT_NOT_SELECTED",
                noMerchant.getErrorCode());
    }
}
