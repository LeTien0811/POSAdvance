package com.posadvance.platform.order.internal.cart;

import com.posadvance.platform.accounting.api.tax.TaxCalculationFacade;
import com.posadvance.platform.accounting.api.tax.TaxCalculationMethod;
import com.posadvance.platform.accounting.api.tax.TaxQuoteLineRequest;
import com.posadvance.platform.accounting.api.tax.TaxQuoteLineResult;
import com.posadvance.platform.accounting.api.tax.TaxQuoteRequest;
import com.posadvance.platform.accounting.api.tax.TaxQuoteResult;
import com.posadvance.platform.accounting.api.tax.TaxResolutionException;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.inventory.api.InventoryHoldApi;
import com.posadvance.platform.order.api.cart.CartContracts.LineCalculation;
import com.posadvance.platform.order.api.cart.CartContracts.Totals;
import com.posadvance.platform.price.api.PricingQueryApi;
import com.posadvance.platform.price.api.PromotionEvaluationApi;
import com.posadvance.platform.product.api.ProductCatalogQueryApi;
import com.posadvance.platform.product.api.ProductCatalogQueryApi.ProductSummaryView;
import com.posadvance.platform.product.api.ProductCatalogQueryApi.ProductUomKey;
import com.posadvance.platform.product.api.ProductCatalogQueryApi.ProductUomView;
import com.posadvance.platform.product.api.ProductCatalogQueryApi.StoreSellableSetting;
import com.posadvance.platform.product.api.ProductUomQueryApi;
import com.posadvance.platform.product.api.VatClassificationApi;
import com.posadvance.platform.product.api.VatClassificationApi.VatSummaryView;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Collection;
import com.posadvance.platform.order.api.cart.CartContracts;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Tính tiền giỏ POS theo lô (Đợt 6, 6A-3): Backend là nguồn sự thật.
 *
 * <p>Một lượt tính cho cả giỏ, số lệnh gọi liên module cố định theo
 * loại dữ liệu chứ không theo số dòng: tóm tắt Product + xác minh
 * đơn vị + cài đặt bán tại Điểm + giá bốn tầng
 * ({@link PricingQueryApi}) + khuyến mãi
 * ({@link PromotionEvaluationApi#evaluateBatch}) + phân loại VAT
 * động ({@link VatClassificationApi}) + thuế
 * ({@link TaxCalculationFacade}) + tồn theo đơn vị
 * ({@link InventoryHoldApi#availabilityByUnit}). Không query chéo
 * schema, không import internal của module khác.</p>
 *
 * <p>Quy tắc đã chốt: khóa dòng là (productId, unitCode); giá 0 đã
 * cấu hình bán được, chưa cấu hình chặn {@code PRICE_NOT_CONFIGURED};
 * khuyến mãi Lon không áp Thùng và trần 50% do engine Price cưỡng
 * chế; VAT tính trên số tiền sau khuyến mãi; không giảm giá thủ
 * công; thiếu tồn chỉ cảnh báo {@code sufficientStock=false} ở giỏ,
 * chặn cứng tại Freeze (6A-4). Caller đã xác minh WorkingContext,
 * quyền POS_OPERATION và quyền sở hữu giỏ trước khi gọi.</p>
 */
@Service
@RequiredArgsConstructor
class CartCalculationService {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int MONEY_SCALE = 2;
    private static final int QTY_SCALE = 4;

    private final ProductCatalogQueryApi catalog;
    private final ProductUomQueryApi productUom;
    private final PricingQueryApi pricing;
    private final PromotionEvaluationApi promotions;
    private final VatClassificationApi vatClassifications;
    private final TaxCalculationFacade taxFacade;
    private final InventoryHoldApi inventory;

    /** Một dòng cần tính; unitCode trống nghĩa là đơn vị cơ sở. */
    record Input(UUID lineId, String productId, String unitCode, BigDecimal quantity) {
    }

    /** Kết quả tính cả giỏ, khóa theo lineId. */
    record Result(Map<UUID, LineCalculation> lines, Totals totals) {
    }

    @Transactional(propagation = Propagation.MANDATORY)
    Result calculate(String merchantId, String storeId, List<Input> inputs) {
        if (inputs == null || inputs.isEmpty()) {
            return new Result(Map.of(), zeroTotals());
        }
        List<String> productIds = inputs.stream().map(Input::productId)
                .distinct().toList();
        Map<String, ProductSummaryView> summaries =
                productUom.findSummariesByIds(merchantId, productIds);
        Map<String, StoreSellableSetting> settings =
                catalog.findStoreSellableSettings(merchantId, storeId, productIds);

        // Chuẩn hóa đơn vị: trống -> đơn vị cơ sở của Product.
        List<Input> normalized = new ArrayList<>();
        for (Input input : inputs) {
            ProductSummaryView summary = summaries.get(input.productId());
            if (summary == null || !merchantId.equals(summary.merchantId())
                    || !"ACTIVE".equals(summary.status())) {
                throw error("CART_PRODUCT_UNAVAILABLE", HttpStatus.CONFLICT);
            }
            if ((summary.categoryId() != null && summary.category() == null)
                    || (summary.category() != null
                    && !"ACTIVE".equals(summary.category().status()))) {
                throw error("CART_CATEGORY_UNAVAILABLE", HttpStatus.CONFLICT);
            }
            StoreSellableSetting setting = settings.get(input.productId());
            if (setting == null || !setting.sellingEnabled() || !setting.posVisible()) {
                throw error("CART_PRODUCT_NOT_SELLABLE_AT_STORE", HttpStatus.CONFLICT);
            }
            String unit = input.unitCode() == null || input.unitCode().isBlank()
                    ? summary.baseUomCode()
                    : input.unitCode().trim().toUpperCase(Locale.ROOT);
            if (unit == null || unit.isBlank()) {
                throw error("CART_PRODUCT_UNAVAILABLE", HttpStatus.CONFLICT);
            }
            normalized.add(new Input(input.lineId(), input.productId(), unit,
                    input.quantity()));
        }

        Map<ProductUomKey, ProductUomView> units = productUom
                .validateProductUomForTransaction(merchantId, normalized.stream()
                        .map(i -> new ProductUomKey(i.productId(), i.unitCode()))
                        .collect(Collectors.toSet()));
        for (Input input : normalized) {
            if (!units.containsKey(new ProductUomKey(input.productId(), input.unitCode()))) {
                throw error("CART_UNIT_UNAVAILABLE", HttpStatus.CONFLICT);
            }
        }

        Instant now = Instant.now();
        Map<PricingQueryApi.ProductUnitKey, PricingQueryApi.EffectivePriceView> prices =
                pricing.resolveEffectivePrices(merchantId, storeId, normalized.stream()
                        .map(i -> new PricingQueryApi.ProductUnitKey(i.productId(), i.unitCode()))
                        .collect(Collectors.toSet()), now);
        for (Input input : normalized) {
            var price = prices.get(new PricingQueryApi.ProductUnitKey(
                    input.productId(), input.unitCode()));
            if (price == null || !price.configured()) {
                throw error(PricingQueryApi.PRICE_NOT_CONFIGURED, HttpStatus.CONFLICT);
            }
        }

        Map<String, PromotionEvaluationApi.PromotionEvaluationView> promoByLine =
                promotions.evaluateBatch(merchantId, storeId, normalized.stream()
                        .map(i -> new PromotionEvaluationApi.PricedLineKey(
                                i.lineId().toString(), i.productId(), i.unitCode(),
                                prices.get(new PricingQueryApi.ProductUnitKey(
                                        i.productId(), i.unitCode())).price(),
                                i.quantity()))
                        .toList(), now);

        // VAT động: phân loại của Product, xác minh ACTIVE + cửa sổ
        // hiệu lực đóng hai đầu theo ngày Việt Nam.
        Set<String> vatCodes = normalized.stream()
                .map(i -> summaries.get(i.productId()).vatClassificationCode())
                .collect(Collectors.toSet());
        if (vatCodes.stream().anyMatch(c -> c == null || c.isBlank())) {
            throw error("VAT_CLASSIFICATION_NOT_CONFIGURED", HttpStatus.CONFLICT);
        }
        Map<String, VatSummaryView> vats =
                vatClassifications.findSummariesByCodes(vatCodes);
        LocalDate today = LocalDate.now(VN_ZONE);
        for (String code : vatCodes) {
            VatSummaryView vat = vats.get(code.trim().toUpperCase(Locale.ROOT));
            if (vat == null || !"ACTIVE".equals(vat.status())
                    || (vat.effectiveFrom() != null && today.isBefore(vat.effectiveFrom()))
                    || (vat.effectiveTo() != null && today.isAfter(vat.effectiveTo()))) {
                throw error("VAT_CLASSIFICATION_UNAVAILABLE", HttpStatus.CONFLICT);
            }
        }

        Map<UUID, InventoryHoldApi.UnitAvailability> availability = new LinkedHashMap<>();
        for (var entry : inventory.availabilityByUnit(merchantId, storeId,
                normalized.stream()
                        .map(i -> new InventoryHoldApi.UnitKey(i.productId(), i.unitCode()))
                        .distinct().toList())) {
            // availabilityByUnit trả theo khóa; dòng trùng khóa dùng chung.
            for (Input input : normalized) {
                if (input.productId().equals(entry.productId())
                        && input.unitCode().equals(entry.unitCode())) {
                    availability.put(input.lineId(), entry);
                }
            }
        }

        // Số tiền dòng sau khuyến mãi là đầu vào thuế; Tax Core quyết
        // định phương pháp + chính sách giá gồm/chưa gồm VAT theo hồ
        // sơ Chuỗi, Order không tự tính VAT bằng enum cũ.
        List<TaxQuoteLineRequest> taxLines = new ArrayList<>();
        Map<UUID, BigDecimal> subtotalByLine = new LinkedHashMap<>();
        Map<UUID, BigDecimal> discountByLine = new LinkedHashMap<>();
        Map<UUID, BigDecimal> netByLine = new LinkedHashMap<>();
        for (Input input : normalized) {
            var price = prices.get(new PricingQueryApi.ProductUnitKey(
                    input.productId(), input.unitCode()));
            var promo = promoByLine.get(input.lineId().toString());
            BigDecimal subtotal = money(price.price().multiply(input.quantity()));
            BigDecimal discount = promo == null ? BigDecimal.ZERO.setScale(MONEY_SCALE)
                    : money(promo.appliedDiscount().multiply(input.quantity()));
            if (discount.compareTo(subtotal) > 0) {
                discount = subtotal;
            }
            BigDecimal net = subtotal.subtract(discount);
            subtotalByLine.put(input.lineId(), subtotal);
            discountByLine.put(input.lineId(), discount);
            netByLine.put(input.lineId(), net);

            ProductSummaryView summary = summaries.get(input.productId());
            VatSummaryView vat = vats.get(summary.vatClassificationCode()
                    .trim().toUpperCase(Locale.ROOT));
            taxLines.add(TaxQuoteLineRequest.builder()
                    .lineId(input.lineId().toString())
                    .merchantProductId(input.productId())
                    .quantity(input.quantity())
                    .unitPrice(promo == null ? price.price()
                            : promo.unitPriceAfterDiscount())
                    .lineAmount(net)
                    .lineAmountBeforeDiscount(subtotal)
                    .allocatedDiscount(discount)
                    .vatClassificationCode(vat.code())
                    .vatTaxTreatment(vat.taxTreatment())
                    .vatRatePercent(vat.ratePercent())
                    .vatRateFraction(vat.rateFraction())
                    .vatEinvoiceTaxCode(vat.einvoiceTaxCode())
                    .discountEligible(false)
                    .build());
        }

        TaxQuoteResult tax;
        try {
            tax = taxFacade.calculateTaxQuote(TaxQuoteRequest.builder()
                    .merchantId(merchantId)
                    .storeId(storeId)
                    .directTurnoverPos(true)
                    .currencyCode(prices.values().stream().allMatch(p->"VND".equals(p.currency()))?"VND":null)
                    .quoteTimestamp(now)
                    .taxPointAt(now)
                    .orderLevelDiscountAmount(BigDecimal.ZERO)
                    .lines(taxLines)
                    .build());
        } catch (TaxResolutionException ex) {
            // Fail-closed nhưng trả mã lỗi nghiệp vụ rõ ràng cho POS,
            // không lộ chi tiết hồ sơ thuế nội bộ.
            throw error(ex.getErrorCode() == null ? "TAX_CALCULATION_UNAVAILABLE"
                    : ex.getErrorCode(), HttpStatus.CONFLICT);
        }
        Map<String, TaxQuoteLineResult> taxByLine = new LinkedHashMap<>();
        if (tax != null && tax.getLines() != null) {
            for (TaxQuoteLineResult line : tax.getLines()) {
                taxByLine.put(line.getLineId(), line);
            }
        }

        // Ton cong don theo quy base dung chung cua san pham
        // (6B-1A-FIX2): 1 Thung + 7 Lon phai so tong 31 Lon voi
        // availableBase, khong so rieng tung dong. SERVICE/khong
        // theo doi ton: sellableQuantity/availableBase null, khong
        // canh bao gia.
        Map<String, BigDecimal> totalBaseByProduct = new LinkedHashMap<>();
        Map<String, BigDecimal> availableBaseByProduct = new LinkedHashMap<>();
        for (Input input : normalized) {
            ProductUomView unit = units.get(
                    new ProductUomKey(input.productId(), input.unitCode()));
            if (unit != null) {
                totalBaseByProduct.merge(input.productId(),
                        input.quantity().multiply(unit.conversionFactor()),
                        BigDecimal::add);
            }
            var stock = availability.get(input.lineId());
            if (stock != null && stock.availableBase() != null) {
                availableBaseByProduct.putIfAbsent(
                        input.productId(), stock.availableBase());
            }
        }

        Map<UUID, LineCalculation> result = new LinkedHashMap<>();
        BigDecimal subtotalTotal = BigDecimal.ZERO;
        BigDecimal discountTotal = BigDecimal.ZERO;
        BigDecimal netTotal = BigDecimal.ZERO;
        BigDecimal taxableTotal = BigDecimal.ZERO;
        BigDecimal vatTotal = BigDecimal.ZERO;
        BigDecimal payableTotal = BigDecimal.ZERO;
        String currency = "VND";
        for (Input input : normalized) {
            ProductUomView unit = units.get(
                    new ProductUomKey(input.productId(), input.unitCode()));
            var price = prices.get(new PricingQueryApi.ProductUnitKey(
                    input.productId(), input.unitCode()));
            var promo = promoByLine.get(input.lineId().toString());
            TaxQuoteLineResult taxLine = taxByLine.get(input.lineId().toString());
            if (taxLine == null) {
                throw error("TAX_CALCULATION_UNAVAILABLE", HttpStatus.CONFLICT);
            }
            ProductSummaryView summary = summaries.get(input.productId());
            VatSummaryView vat = vats.get(summary.vatClassificationCode()
                    .trim().toUpperCase(Locale.ROOT));
            var stock = availability.get(input.lineId());
            BigDecimal sellable = stock == null ? null : stock.sellableQuantity();
            BigDecimal availableBase = availableBaseByProduct.get(input.productId());
            BigDecimal totalBase = totalBaseByProduct.get(input.productId());
            boolean sufficient = sellable == null || availableBase == null
                    || totalBase == null
                    || totalBase.compareTo(availableBase) <= 0;
            BigDecimal baseQuantity = input.quantity()
                    .multiply(unit.conversionFactor())
                    .setScale(QTY_SCALE, RoundingMode.HALF_UP);
            currency = price.currency();

            LineCalculation line = new LineCalculation(
                    input.productId(), input.unitCode(), input.quantity(),
                    unit.conversionFactor(), unit.baseUomCode(), baseQuantity,
                    price.price(), price.appliedTier().name(), price.priceRuleId(),
                    price.currency(),
                    promo == null ? null : promo.promotionId(),
                    promo == null ? null : promo.promotionName(),
                    promo == null ? null : promo.nominalDiscount(),
                    promo == null ? null : promo.appliedDiscount(),
                    promo == null ? null : promo.cappedByLegalLimit(),
                    promo == null ? null : promo.concentratedProgram(),
                    promo == null ? price.price() : promo.unitPriceAfterDiscount(),
                    subtotalByLine.get(input.lineId()),
                    discountByLine.get(input.lineId()),
                    netByLine.get(input.lineId()),
                    vat.code(), vat.taxTreatment(), vat.ratePercent(),
                    vat.rateFraction(), vat.einvoiceTaxCode(),
                    taxLine.getTaxCategory() == null ? null
                            : taxLine.getTaxCategory().name(),
                    taxLine.getTaxRateCode(),
                    taxLine.getTaxableBase(), taxLine.getVatAmount(),
                    taxLine.getLinePayable(), sellable, sufficient,
                    summary.trackInventory(), summary.productKind(),
                    summary.name(), summary.sku(),
                    promo == null ? null : promo.promotionVersion(),
                    promo == null ? null : promo.promotionItemId(),
                    tax.getCalculationMethod()==null?null:tax.getCalculationMethod().name(),taxLine.getDirectTurnover());
            result.put(input.lineId(), line);
            subtotalTotal = subtotalTotal.add(line.lineSubtotal());
            discountTotal = discountTotal.add(line.lineDiscountTotal());
            netTotal = netTotal.add(line.lineNetTotal());
            taxableTotal = taxableTotal.add(zeroIfNull(line.taxableBase()));
            vatTotal = vatTotal.add(zeroIfNull(line.vatAmount()));
            payableTotal = payableTotal.add(zeroIfNull(line.linePayable()));
        }
        BigDecimal sellerVat=directVat(result.values());
        Totals totals = new Totals(money(subtotalTotal), money(discountTotal),
                money(netTotal), money(taxableTotal), money(vatTotal),
                money(payableTotal), currency, sellerVat);
        return new Result(Map.copyOf(result), totals);
    }

    static BigDecimal directVat(Collection<LineCalculation> lines) {
        if (lines.stream().noneMatch(l->l.directTurnover()!=null)) return null;
        return lines.stream().map(l->l.directTurnover().sellerVatAmount()).reduce(BigDecimal.ZERO,BigDecimal::add);
    }

    void validateFrozenTax(String merchant,String store,CartContracts.Preparation prep) {
        var saved=prep.lines().stream().map(CartContracts.PreparedLine::calculation).toList();
        if (saved.isEmpty() || saved.stream().anyMatch(java.util.Objects::isNull))
            throw error("CART_PREPARATION_CHANGED",HttpStatus.CONFLICT);
        var now=Instant.now();
        // Historical V5_163 frozen lines have classified Credit quotes, but no method field.
        // Treat them as Credit only for validation; never rewrite the historical preparation.
        boolean legacyCredit = saved.stream().allMatch(l -> l.taxCalculationMethod() == null
                && l.directTurnover() == null && l.vatClassificationCode() != null
                && l.vatTaxTreatment() != null && l.taxableBase() != null && l.vatAmount() != null);
        if (!legacyCredit && saved.stream().anyMatch(l -> l.taxCalculationMethod() == null))
            throw error("CART_PREPARATION_CHANGED",HttpStatus.CONFLICT);
        var method=legacyCredit ? TaxCalculationMethod.CREDIT_METHOD
                : TaxCalculationMethod.valueOf(saved.getFirst().taxCalculationMethod());
        if (!legacyCredit && saved.stream().anyMatch(l->!method.name().equals(l.taxCalculationMethod())))
            throw error("CART_PREPARATION_CHANGED",HttpStatus.CONFLICT);
        try {
            taxFacade.requireEffectiveMethod(merchant,now,method);
            if (method==TaxCalculationMethod.DIRECT_METHOD) {
                var inputs=prep.lines().stream().map(l->TaxQuoteLineRequest.builder().merchantProductId(l.productId())
                        .lineId(l.lineId().toString()).lineAmount(l.calculation().lineNetTotal()).build()).toList();
                var check=taxFacade.calculateTaxQuote(TaxQuoteRequest.builder().merchantId(merchant).storeId(store)
                        .directTurnoverPos(true).currencyCode(prep.currencyCode()).taxPointAt(now).quoteTimestamp(now)
                        .calculationMethod(method).lines(inputs).build());
                if (check.getLines().size()!=saved.size())
                    throw error("CART_PREPARATION_CHANGED",HttpStatus.CONFLICT);
                for (int i=0;i<saved.size();i++) if (!java.util.Objects.equals(saved.get(i).directTurnover(),check.getLines().get(i).getDirectTurnover()))
                    throw error("CART_PREPARATION_CHANGED",HttpStatus.CONFLICT);
            }
        } catch (TaxResolutionException ex) {
            throw error("CART_PREPARATION_CHANGED",HttpStatus.CONFLICT);
        }
    }

    private static Totals zeroTotals() {
        BigDecimal zero = BigDecimal.ZERO.setScale(MONEY_SCALE);
        return new Totals(zero, zero, zero, zero, zero, zero, "VND");
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    private static BigDecimal zeroIfNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static BusinessException error(String code, HttpStatus status) {
        return new BusinessException(code, status);
    }
}
