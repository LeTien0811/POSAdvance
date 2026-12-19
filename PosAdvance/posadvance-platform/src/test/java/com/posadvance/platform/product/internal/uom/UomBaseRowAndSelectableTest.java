package com.posadvance.platform.product.internal.uom;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.price.api.PricingQueryApi;
import com.posadvance.platform.product.api.UnitOfMeasureApi.BaseUnitPriceInput;
import com.posadvance.platform.product.api.UnitOfMeasureApi.ProductUnitConversionDto;
import com.posadvance.platform.product.api.UnitOfMeasureApi.UnitDto;
import com.posadvance.platform.product.internal.repository.MerchantProductAssignmentRepository;
import com.posadvance.platform.product.internal.repository.ProductRepository;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureService.CreateMerchantUnitCommand;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Dot 3B Commit 2a regression: listSellingUnitOptions/resolveForCheckout
 * doc dong base truc tiep tu product_unit_conversions (is_base=true)
 * khong nhan doi don vi co so, don vi rieng merchant_units chon duoc
 * trong dropdown/checkout, ma UOM moi 25-32 ky tu tao duoc, 33 bi chan.
 * Mock store; chua chay phia Muse (NOT_RUN).
 */
class UomBaseRowAndSelectableTest {

    private final UnitOfMeasureStore store = mock(UnitOfMeasureStore.class);
    private final CurrentActorContextProvider actors =
            mock(CurrentActorContextProvider.class);
    private final PricingQueryApi pricing = mock(PricingQueryApi.class);
    private final UnitOfMeasureService service = new UnitOfMeasureService(
            store, mock(ProductRepository.class),
            mock(MerchantProductAssignmentRepository.class), actors,
            mock(OrganizationBranchApi.class));

    {
        // Đợt 4 Commit 2a: giá đơn vị phụ qua PricingQueryApi.
        ReflectionTestUtils.setField(service, "pricingQueryApi", pricing);
    }

    private final UUID baseId = UUID.randomUUID();
    private final UUID thungId = UUID.randomUUID();

    private UnitDto unit(String code, String source) {
        return new UnitDto(code, "Ten " + code, code.toLowerCase(), "COUNT", "ACTIVE",
                0, false, null, null, 0L, OffsetDateTime.now(), source, null, false);
    }

    private ProductUnitConversionDto conversion(
            UUID id, String code, String factor, boolean base) {
        return new ProductUnitConversionDto(id, "m1", "p1", code, "Ten " + code,
                code.toLowerCase(), "PACKAGING", 0, false, "LON",
                new BigDecimal(factor), "MERCHANT_PACKAGING", "ACTIVE", 1L,
                false, OffsetDateTime.now(), base, base ? "8930001" : "8930024");
    }

    @BeforeEach
    void setUp() {
        when(actors.current()).thenReturn(new CurrentActorContext(
                "MERCHANT", "subject-1", "member-1", "m1", "OWNER",
                MembershipDomain.MERCHANT, null, null, null, null, null, null,
                "issuer", "ACTIVE", null, null, "g1", null, "role-1"));
    }

    @Test
    void sellingOptionsReadBaseRowDirectlyWithoutDuplication() {
        when(store.findUnitsByCodes(any())).thenReturn(Map.of("LON", unit("LON", "SYSTEM")));
        when(store.findMerchantUnitsByCodes(eq("m1"), any())).thenReturn(Map.of());
        when(store.listActiveConversionsBatch(eq("m1"), any())).thenReturn(Map.of(
                "p1", List.of(
                        conversion(baseId, "LON", "1", true),
                        conversion(thungId, "THUNG_RIENG", "24", false))));
        var thungKey = new PricingQueryApi.ProductUnitKey("p1", "THUNG_RIENG");
        when(pricing.resolveEffectivePrices(eq("m1"), eq("s1"), any(), any()))
                .thenReturn(Map.of(thungKey, new PricingQueryApi.EffectivePriceView(
                        "s1", "p1", "THUNG_RIENG", true, null, BigDecimal.ZERO,
                        "VND", "MANUAL", PricingQueryApi.AppliedTier.MERCHANT_BASE,
                        "mb-thung", null, null, 1L)));

        var options = service.listSellingUnitOptions(
                "m1", "s1", "p1", "LON", new BigDecimal("15000"), "VND");
        assertEquals(2, options.size());
        assertEquals(1, options.stream().filter(o -> o.isBaseUnit()).count());
        assertEquals(baseId, options.get(0).conversionId());
        assertTrue(options.get(0).priceConfigured());
        // Gia tuong minh 0 da cau hinh, khong phai PRICE_NOT_CONFIGURED.
        assertTrue(options.get(1).priceConfigured());
        assertEquals(BigDecimal.ZERO, options.get(1).effectivePrice());
    }

    @Test
    void resolveCheckoutBaseRowAndMerchantUnit() {
        when(store.findActiveConversionBySellingUnit("m1", "p1", "LON"))
                .thenReturn(Optional.of(conversion(baseId, "LON", "1", true)));
        when(store.findUnitsByCodes(any())).thenReturn(Map.of("LON", unit("LON", "SYSTEM")));
        when(store.findMerchantUnitsByCodes(eq("m1"), any())).thenReturn(Map.of());
        var base = service.resolveForCheckout(
                "m1", "s1", "p1", "LON", "LON", new BigDecimal("3"));
        assertTrue(base.isBaseUnit());
        assertEquals(baseId, base.conversionId());
        assertEquals(new BigDecimal("3.0000"), base.baseQuantity());

        when(store.findActiveConversionBySellingUnit("m1", "p1", "THUNG_RIENG"))
                .thenReturn(Optional.of(conversion(thungId, "THUNG_RIENG", "24", false)));
        when(store.findUnitsByCodes(any())).thenReturn(Map.of());
        when(store.findMerchantUnitsByCodes(eq("m1"), any()))
                .thenReturn(Map.of("THUNG_RIENG", unit("THUNG_RIENG", "MERCHANT")));
        var thungKey = new PricingQueryApi.ProductUnitKey("p1", "THUNG_RIENG");
        when(pricing.resolveEffectivePrices(eq("m1"), eq("s1"), any(), any()))
                .thenReturn(Map.of(thungKey, new PricingQueryApi.EffectivePriceView(
                        "s1", "p1", "THUNG_RIENG", true, null,
                        new BigDecimal("330000"), "VND", "MANUAL",
                        PricingQueryApi.AppliedTier.STORE_BASE,
                        "sb-thung", null, null, 2L)));
        var sub = service.resolveForCheckout(
                "m1", "s1", "p1", "LON", "THUNG_RIENG", new BigDecimal("2"));
        assertFalse(sub.isBaseUnit());
        assertEquals(new BigDecimal("48.0000"), sub.baseQuantity());
        assertEquals(new BigDecimal("330000"), sub.explicitSellingUnitPrice());
        assertEquals("STORE_BASE", sub.priceTier());
        assertEquals("sb-thung", sub.priceRuleId());

        // Chưa cấu hình giá đơn vị phụ: fail-closed, không suy từ Lon.
        when(pricing.resolveEffectivePrices(eq("m1"), eq("s1"), any(), any()))
                .thenReturn(Map.of(thungKey,
                        PricingQueryApi.EffectivePriceView.notConfigured(
                                "s1", "p1", "THUNG_RIENG")));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.resolveForCheckout(
                        "m1", "s1", "p1", "LON", "THUNG_RIENG", new BigDecimal("1")));
        assertEquals("PRICE_NOT_CONFIGURED", ex.getMessage());
    }

    @Test
    void dropdownIncludesMerchantUnitsOfOwnMerchantOnly() {
        when(store.findActiveSystemUnits(any(Integer.class)))
                .thenReturn(List.of(unit("LON", "SYSTEM")));
        when(store.findActiveMerchantUnits(eq("m1"), any(Integer.class)))
                .thenReturn(List.of(unit("THUNG_RIENG", "MERCHANT")));
        var units = service.listForMerchant(null, null, false);
        assertEquals(List.of("LON", "THUNG_RIENG"),
                units.stream().map(UnitDto::code).toList());
    }

    @Test
    void newCodeLength32Allowed33Blocked() {
        String code32 = "A".repeat(32);
        when(store.existsSystemCode(code32)).thenReturn(false);
        when(store.findMerchantUnit("m1", code32))
                .thenReturn(Optional.empty(), Optional.of(unit(code32, "MERCHANT")));
        var created = service.createMerchantUnit(null, null,
                new CreateMerchantUnitCommand(code32, "Don vi dai", "dv",
                        "COUNT", 0, false, null, null));
        assertEquals(code32, created.code());

        BusinessException tooLong = assertThrows(BusinessException.class, () ->
                service.createMerchantUnit(null, null,
                        new CreateMerchantUnitCommand("A".repeat(33), "Don vi dai",
                                "dv", "COUNT", 0, false, null, null)));
        assertEquals("UOM_CODE_TOO_LONG", tooLong.getMessage());
    }
}
