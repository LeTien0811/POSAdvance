package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.catalog.api.dto.EffectiveProductPriceDto;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.exception.ResourceNotFoundException;
import com.posadvance.platform.catalog.api.dto.PriceBatchQuoteRequest;
import com.posadvance.platform.catalog.api.dto.PriceQuoteRequest;
import com.posadvance.platform.catalog.api.dto.PriceBatchQuoteResponse;
import com.posadvance.platform.catalog.api.dto.PriceQuoteResponse;
import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.catalog.api.enums.PriceSource;
import com.posadvance.platform.price.api.PricingQueryApi;
import com.posadvance.platform.price.api.PromotionEvaluationApi;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.price.internal.entity.*;
import com.posadvance.platform.price.internal.repository.*;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class PriceCalculationService {

    private final ScheduledProductPricingRepository scheduledPricingRepository;
    private final StoreProductBasePriceRepository storeBasePriceRepository;
    private final MerchantProductBasePriceRepository merchantBasePriceRepository;
    private final SystemProductBasePriceRepository systemBasePriceRepository;
    private final PromotionRepository promotionRepository;
    private final PromotionStoreRepository promotionStoreRepository;
    private final PromotionItemRepository promotionItemRepository;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductApi> productApiProvider;

    /**
     * Lấy bean ProductApi thật do module sở hữu cung cấp.
     *
     * <p>BLOCKED_DECISION: contract này chưa có implementation đã chốt nguồn
     * dữ liệu/tenant scope, nên consumer chỉ giữ ObjectProvider để Spring
     * context khởi động được. Thiếu bean (hoặc có nhiều bean) thì dừng ngay
     * tại điểm dùng với lỗi 503 PRODUCT_PROVIDER_UNAVAILABLE: không trả dữ liệu giả, không bỏ qua
     * kiểm tra tenant/permission và không để NullPointerException che lỗi.
     * Khi module sở hữu có implementation thật, helper này tự nhận bean đó.</p>
     */
    private com.posadvance.platform.product.api.ProductApi productApi() {
        com.posadvance.platform.product.api.ProductApi provider = productApiProvider == null ? null : productApiProvider.getIfUnique();
        if (provider == null) {
            throw new BusinessException("PRODUCT_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return provider;
    }


    // Đợt 4 Commit 1: đường đọc cũ là giá đơn vị cơ sở; dòng giá đơn vị
    // phụ (hấp thụ từ product_selling_unit_prices) không được rò vào
    // quote/batch cũ hay gây AMBIGUOUS_PRICE. Commit 2a thay bằng
    // PricingQueryApi theo (productId, unitCode).
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PricingUnitResolver pricingUnitResolver;

    // Đợt 4 Commit 2a: giải giá gốc một nguồn qua PricingQueryApi
    // (4 tầng theo productId+unitCode). Field-inject không đổi
    // constructor; thiếu bean (test dựng tay) thì dựng impl từ chính
    // repository của module, hành vi không đổi.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PricingQueryApi pricingQueryApi;

    private PricingQueryApi pricingQuery() {
        return pricingQueryApi != null ? pricingQueryApi
                : new PricingQueryApiImpl(merchantBasePriceRepository,
                        storeBasePriceRepository, scheduledPricingRepository);
    }

    /**
     * Engine khuyến mãi Multi-UOM duy nhất (Đợt 5 Commit 2a) dựng từ
     * chính repository của module để không đổi constructor hiện hữu;
     * bean Spring PromotionEvaluationService dùng cùng lõi chọn thắng.
     * STACKING/BUY_X_GET_Y không áp bất kể cờ cấu hình cũ.
     */
    private PromotionEvaluationApi promotionEvaluation() {
        return new PromotionEvaluationService(promotionRepository,
                promotionItemRepository, promotionStoreRepository);
    }

    /** LocalDateTime lịch giá cũ là giờ tường Asia/Ho_Chi_Minh. */
    private static Instant toPricingInstant(LocalDateTime local) {
        return local == null ? null
                : local.atZone(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant();
    }

    private Map<String, String> baseUnits(String merchantId, Collection<String> productIds) {
        return pricingUnitResolver == null ? Map.of()
                : pricingUnitResolver.baseUnitsOf(merchantId, productIds);
    }

    /**
     * Giữ dòng đơn vị cơ sở cho mỗi sản phẩm. Không biết đơn vị cơ sở
     * thì chỉ giữ dòng unit_code NULL (legacy chưa ánh xạ) hoặc dòng
     * duy nhất của sản phẩm; nhiều dòng khác đơn vị mà không phân giải
     * được thì fail-closed bỏ qua thay vì chọn bừa một giá.
     */
    static <T> List<T> baseUnitRows(List<T> rows, Map<String, String> baseUnitByProduct,
                                    java.util.function.Function<T, String> productOf,
                                    java.util.function.Function<T, String> unitOf) {
        Map<String, List<T>> byProduct = new HashMap<>();
        for (T row : rows) {
            byProduct.computeIfAbsent(productOf.apply(row), k -> new ArrayList<>()).add(row);
        }
        List<T> result = new ArrayList<>();
        byProduct.forEach((productId, productRows) -> {
            String base = baseUnitByProduct.get(productId);
            if (base != null) {
                productRows.stream().filter(r -> base.equals(unitOf.apply(r)))
                        .forEach(result::add);
            } else if (productRows.size() == 1) {
                result.add(productRows.get(0));
            } else {
                productRows.stream().filter(r -> unitOf.apply(r) == null)
                        .forEach(result::add);
            }
        });
        return result;
    }

    @Transactional(readOnly = true)
    public PriceQuoteResponse calculatePrice(PriceQuoteRequest request) {
        return calculateAt(request, LocalDateTime.now());
    }

    private PriceQuoteResponse calculateAt(PriceQuoteRequest request, LocalDateTime now) {
        if (request == null || request.getMerchantProductId() == null || request.getMerchantProductId().isBlank()
                || request.getQuantity() == null || request.getQuantity().signum() <= 0) {
            throw new BusinessException("PRICE_INVALID_INPUT", HttpStatus.BAD_REQUEST);
        }
        // 1. Xác định Merchant ID và thông tin sản phẩm
        String merchantId = request.getMerchantId();
        if (merchantId == null || merchantId.isBlank()) {
            merchantId = SecurityUtils.getCurrentMerchantIdOptional();
        }

        ProductSummaryDto product = productApi().getProductSummaryById(request.getMerchantProductId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy sản phẩm với ID: " + request.getMerchantProductId()));

        if (merchantId == null || !merchantId.equals(product.merchantId())
                || (product.storeId() != null && !product.storeId().equals(request.getStoreId()))) {
            throw new BusinessException("PRICE_PRODUCT_SCOPE_DENIED", HttpStatus.FORBIDDEN);
        }
        String actorMerchant = SecurityUtils.getCurrentMerchantIdOptional();
        if (actorMerchant != null && !actorMerchant.equals(merchantId)) {
            throw new BusinessException("PRICE_MERCHANT_SCOPE_DENIED", HttpStatus.FORBIDDEN);
        }

        // 2. Giải giá gốc 4 tầng tenant theo đơn vị cơ sở qua
        // PricingQueryApi (ADR-PRICING-004: không fallback System
        // base, giá 0 đã cấu hình hợp lệ, chưa cấu hình fail-closed).
        String baseUnitCode = PricingUnitResolver.normalize(product.unitCode());
        if (baseUnitCode == null) {
            baseUnitCode = baseUnits(merchantId, List.of(request.getMerchantProductId()))
                    .get(request.getMerchantProductId());
        }
        if (baseUnitCode == null) {
            throw new BusinessException(
                    "PRICE_NOT_CONFIGURED: Không xác định được đơn vị cơ sở của sản phẩm "
                            + request.getMerchantProductId(),
                    HttpStatus.NOT_FOUND);
        }
        var key = new PricingQueryApi.ProductUnitKey(
                request.getMerchantProductId(), baseUnitCode);
        PricingQueryApi.EffectivePriceView view = pricingQuery()
                .resolveEffectivePrices(merchantId, request.getStoreId(),
                        List.of(key), Instant.now())
                .get(key);
        if (view == null || !view.configured()) {
            throw new BusinessException(
                    "PRICE_NOT_CONFIGURED: Không tìm thấy giá bán hợp lệ cho sản phẩm "
                            + request.getMerchantProductId(),
                    HttpStatus.NOT_FOUND);
        }
        return quote(merchantId, request.getStoreId(), request.getMerchantProductId(),
                baseUnitCode, request.getQuantity(), view.price(),
                PriceSource.valueOf(view.appliedTier().name()),
                view.version(), view.priceRuleId(), now);
    }

    /** Pricing-internal evaluation from a persisted frozen base. Never resolves a live base price. */
    @Transactional(readOnly=true)
    public PriceQuoteResponse reevaluateFrozen(PriceQuoteResponse frozen,BigDecimal quantity) {
        if(frozen==null || quantity==null || quantity.signum()<=0 || frozen.getBaseUnitPrice()==null || frozen.getBaseUnitPrice().signum()<0
                || frozen.getPriceSource()==null || frozen.getPriceSource()==PriceSource.SYSTEM_BASE || !"VND".equals(frozen.getCurrencyCode()))
            throw new BusinessException("CART_PRICE_FROZEN_INPUT_INVALID",HttpStatus.CONFLICT);
        // Frozen giữ giá gốc snapshot, không giải lại giá sống; đơn vị
        // lấy từ snapshot, quote cũ thiếu unitCode thì phân giải đơn vị
        // cơ sở, không phân giải được thì không áp khuyến mãi wildcard.
        String unitCode = PricingUnitResolver.normalize(frozen.getUnitCode());
        if (unitCode == null) {
            unitCode = baseUnits(frozen.getMerchantId(),
                    List.of(frozen.getMerchantProductId()))
                    .get(frozen.getMerchantProductId());
        }
        return quote(frozen.getMerchantId(),frozen.getStoreId(),frozen.getMerchantProductId(),unitCode,quantity,frozen.getBaseUnitPrice(),
                frozen.getPriceSource(),frozen.getPriceVersion(),frozen.getSourcePriceId(),LocalDateTime.now());
    }
    private PriceQuoteResponse quote(String merchantId,String storeId,String productId,String unitCode,BigDecimal quantity,
            BigDecimal baseUnitPrice,PriceSource priceSource,Long priceVersion,String sourcePriceId,LocalDateTime now) {
        // 3. Đánh giá khuyến mãi Multi-UOM qua engine duy nhất: đúng
        // product+unit đã quét, trần 50% clamp, rớt hạng cạn ngân sách.
        var evaluated = promotionEvaluation().evaluateBatch(merchantId, storeId,
                List.of(new PromotionEvaluationApi.PricedLineKey(
                        productId, productId, unitCode, baseUnitPrice, quantity)),
                Promotion.toInstant(now)).get(productId);
        BigDecimal unitPriceAfterDiscount = evaluated == null
                ? baseUnitPrice : evaluated.unitPriceAfterDiscount();
        List<PriceQuoteResponse.PromotionDetails> details = evaluated == null
                ? List.of() : List.of(promotionDetails(evaluated));
        PriceQuoteResponse.PromotionDetails bestPromoDetails = details.isEmpty() ? null : details.get(0);

        // 4. Tính toán tổng tiền dòng (Line totals)
        BigDecimal lineSubtotal = baseUnitPrice.multiply(quantity).setScale(2, RoundingMode.HALF_UP);
        BigDecimal lineTotal = unitPriceAfterDiscount.multiply(quantity).setScale(2, RoundingMode.HALF_UP);
        BigDecimal lineDiscountTotal = lineSubtotal.subtract(lineTotal).max(BigDecimal.ZERO);

        return PriceQuoteResponse.builder()
                .merchantId(merchantId)
                .storeId(storeId)
                .merchantProductId(productId)
                .unitCode(unitCode)
                .quantity(quantity)
                .currencyCode("VND")
                .baseUnitPrice(baseUnitPrice)
                .priceSource(priceSource)
                .priceVersion(priceVersion)
                .sourcePriceId(sourcePriceId)
                .promotion(bestPromoDetails)
                .appliedPromotions(details)
                .unitPriceAfterDiscount(unitPriceAfterDiscount)
                .lineSubtotal(lineSubtotal)
                .lineDiscountTotal(lineDiscountTotal)
                .lineTotal(lineTotal)
                .calculatedAt(now)
                .build();
    }

    @Transactional(readOnly = true)
    public PriceBatchQuoteResponse calculateBatch(PriceBatchQuoteRequest request) {
        if (request == null) throw new BusinessException("PRICE_INVALID_BATCH", HttpStatus.BAD_REQUEST);
        String merchantId = request.getMerchantId();
        if (merchantId == null || merchantId.isBlank()) {
            merchantId = SecurityUtils.getCurrentMerchantIdOptional();
        }

        if (request.getItems() == null || request.getItems().isEmpty() || request.getItems().size() > 100) {
            throw new BusinessException("PRICE_INVALID_BATCH", HttpStatus.BAD_REQUEST);
        }
        Set<String> seen = new HashSet<>();
        for (var item : request.getItems()) {
            if (item == null || item.getMerchantProductId() == null || !seen.add(item.getMerchantProductId())) {
                throw new BusinessException("PRICE_DUPLICATE_OR_INVALID_PRODUCT", HttpStatus.BAD_REQUEST);
            }
        }
        LocalDateTime batchTime = LocalDateTime.now();
        List<PriceQuoteResponse> results = new ArrayList<>();
        BigDecimal totalSubtotal = BigDecimal.ZERO;
        BigDecimal totalDiscount = BigDecimal.ZERO;
        BigDecimal totalFinal = BigDecimal.ZERO;

        for (PriceBatchQuoteRequest.ItemQuote item : request.getItems()) {
                PriceQuoteRequest singleReq = PriceQuoteRequest.builder()
                        .merchantId(merchantId)
                        .storeId(request.getStoreId())
                        .merchantProductId(item.getMerchantProductId())
                        .systemProductId(item.getSystemProductId())
                        .quantity(item.getQuantity())
                        .build();

                PriceQuoteResponse quote = calculateAt(singleReq, batchTime);
                results.add(quote);

                totalSubtotal = totalSubtotal.add(quote.getLineSubtotal());
                totalDiscount = totalDiscount.add(quote.getLineDiscountTotal());
                totalFinal = totalFinal.add(quote.getLineTotal());

        }

        return PriceBatchQuoteResponse.builder()
                .merchantId(merchantId)
                .storeId(request.getStoreId())
                .items(results)
                .totalSubtotal(totalSubtotal)
                .totalDiscount(totalDiscount)
                .totalFinal(totalFinal)
                .calculatedAt(LocalDateTime.now())
                .build();
    }

    /**
     * Lấy giá hiệu lực hàng loạt cho một Store: giá gốc đơn vị cơ sở
     * qua PricingQueryApi (một query mỗi tầng), khuyến mãi áp sau
     * qua điểm nối hiện hữu. Giá 0 đã cấu hình giữ configured=true.
     */
    @Transactional(readOnly = true)
    public Map<String, EffectiveProductPriceDto> getEffectiveBatchPrices(
            String merchantId,
            String storeId,
            Collection<String> merchantProductIds,
            LocalDateTime atTime) {
        if (merchantProductIds == null || merchantProductIds.isEmpty()) {
            return Collections.emptyMap();
        }
        LocalDateTime now = atTime != null ? atTime : LocalDateTime.now();
        Map<String, PricingQueryApi.EffectivePriceView> views =
                baseUnitViews(merchantId, storeId, merchantProductIds, now);
        // Khuyến mãi danh mục POS theo đơn vị cơ sở qua engine theo lô
        // (một đơn vị, không suy bậc số lượng); chưa cấu hình giá thì
        // effectivePrice null nên engine bỏ qua, không bịa giảm.
        Map<String, String> baseUnitByProduct = baseUnits(merchantId, merchantProductIds);
        List<PromotionEvaluationApi.PricedLineKey> lines = merchantProductIds.stream()
                .distinct()
                .map(pid -> {
                    var view = views.get(pid);
                    return new PromotionEvaluationApi.PricedLineKey(pid, pid,
                            baseUnitByProduct.get(pid),
                            view != null && view.configured() ? view.price() : null,
                            BigDecimal.ONE);
                }).toList();
        Map<String, PromotionEvaluationApi.PromotionEvaluationView> promoMap =
                promotionEvaluation().evaluateBatch(merchantId, storeId, lines,
                        Promotion.toInstant(now));
        Map<String, EffectiveProductPriceDto> result = new HashMap<>();
        for (String pid : merchantProductIds) {
            PricingQueryApi.EffectivePriceView view = views.get(pid);
            if (view == null || !view.configured()) {
                result.put(pid, notConfiguredDto(pid));
            } else {
                var promo = promoMap.get(pid);
                result.put(pid, toDto(pid, view,
                        promo != null ? promo.unitPriceAfterDiscount() : view.price(),
                        promo != null, promo != null ? promo.promotionName() : null));
            }
        }
        return result;
    }

    /** Giá gốc hàng loạt cấp Chuỗi Kinh Doanh (hai tầng Chuỗi). */
    @Transactional(readOnly = true)
    public Map<String, EffectiveProductPriceDto> getMerchantBatchPrices(
            String merchantId,
            Collection<String> merchantProductIds,
            LocalDateTime atTime) {
        if (merchantProductIds == null || merchantProductIds.isEmpty()) {
            return Collections.emptyMap();
        }
        LocalDateTime now = atTime != null ? atTime : LocalDateTime.now();
        Map<String, PricingQueryApi.EffectivePriceView> views =
                baseUnitViews(merchantId, null, merchantProductIds, now);
        Map<String, EffectiveProductPriceDto> result = new HashMap<>();
        for (String pid : merchantProductIds) {
            PricingQueryApi.EffectivePriceView view = views.get(pid);
            result.put(pid, view == null || !view.configured()
                    ? notConfiguredDto(pid)
                    : toDto(pid, view, view.price(), false, null));
        }
        return result;
    }

    /**
     * Ma trận giá nhiều Điểm qua resolveEffectivePricesForStores
     * (query cố định theo tầng); tầng Chuỗi kèm theo của contract
     * mới không lộ vào ma trận cũ theo Điểm.
     */
    @Transactional(readOnly = true)
    public Map<String, Map<String, EffectiveProductPriceDto>> getMatrixBatchPrices(
            String merchantId,
            Collection<String> storeIds,
            Collection<String> merchantProductIds,
            LocalDateTime atTime) {
        if (storeIds == null || storeIds.isEmpty()
                || merchantProductIds == null || merchantProductIds.isEmpty()) {
            return Collections.emptyMap();
        }
        LocalDateTime now = atTime != null ? atTime : LocalDateTime.now();
        Map<String, String> baseUnitByProduct = baseUnits(merchantId, merchantProductIds);
        List<PricingQueryApi.ProductUnitKey> keys = merchantProductIds.stream()
                .filter(pid -> baseUnitByProduct.get(pid) != null)
                .map(pid -> new PricingQueryApi.ProductUnitKey(pid, baseUnitByProduct.get(pid)))
                .distinct().toList();
        Map<PricingQueryApi.StoreProductUnitKey, PricingQueryApi.EffectivePriceView> views =
                keys.isEmpty() ? Map.of()
                        : pricingQuery().resolveEffectivePricesForStores(
                                merchantId, storeIds, keys, toPricingInstant(now));
        Map<String, Map<String, EffectiveProductPriceDto>> matrixResult = new HashMap<>();
        for (String storeId : storeIds) {
            Map<String, EffectiveProductPriceDto> storeProductPrices = new HashMap<>();
            for (String pid : merchantProductIds) {
                String baseUnit = baseUnitByProduct.get(pid);
                PricingQueryApi.EffectivePriceView view = baseUnit == null ? null
                        : views.get(new PricingQueryApi.StoreProductUnitKey(
                                storeId, pid, baseUnit));
                storeProductPrices.put(pid, view == null || !view.configured()
                        ? notConfiguredDto(pid)
                        : toDto(pid, view, view.price(), false, null));
            }
            matrixResult.put(storeId, storeProductPrices);
        }
        return matrixResult;
    }

    /** Giá gốc đơn vị cơ sở theo lô; sản phẩm thiếu đơn vị cơ sở vắng mặt (fail-closed). */
    private Map<String, PricingQueryApi.EffectivePriceView> baseUnitViews(
            String merchantId, String storeId,
            Collection<String> merchantProductIds, LocalDateTime atTime) {
        Map<String, String> baseUnitByProduct = baseUnits(merchantId, merchantProductIds);
        List<PricingQueryApi.ProductUnitKey> keys = merchantProductIds.stream()
                .filter(pid -> baseUnitByProduct.get(pid) != null)
                .map(pid -> new PricingQueryApi.ProductUnitKey(pid, baseUnitByProduct.get(pid)))
                .distinct().toList();
        if (keys.isEmpty()) {
            return Map.of();
        }
        Map<PricingQueryApi.ProductUnitKey, PricingQueryApi.EffectivePriceView> resolved =
                pricingQuery().resolveEffectivePrices(
                        merchantId, storeId, keys, toPricingInstant(atTime));
        Map<String, PricingQueryApi.EffectivePriceView> result = new HashMap<>();
        resolved.forEach((key, view) -> result.put(key.productId(), view));
        return result;
    }

    private EffectiveProductPriceDto toDto(
            String productId, PricingQueryApi.EffectivePriceView view,
            BigDecimal effectivePrice, boolean hasPromotion, String promotionName) {
        return EffectiveProductPriceDto.builder()
                .merchantProductId(productId)
                .baseSalePrice(view.price())
                .effectivePrice(effectivePrice)
                .priceSource(PriceSource.valueOf(view.appliedTier().name()))
                .priceVersion(view.version())
                .sourcePriceId(view.priceRuleId())
                .priceConfigured(true)
                .currencyCode(view.currency())
                .hasPromotion(hasPromotion)
                .promotionName(promotionName)
                .build();
    }

    private EffectiveProductPriceDto notConfiguredDto(String productId) {
        return EffectiveProductPriceDto.builder()
                .merchantProductId(productId)
                .baseSalePrice(null)
                .effectivePrice(null)
                .priceSource(null)
                .priceVersion(null)
                .sourcePriceId(null)
                .priceConfigured(false)
                .currencyCode("VND")
                .hasPromotion(false)
                .promotionName(null)
                .build();
    }

    /**
     * Lấy danh sách Product IDs đã được cấu hình giá bán (tại Store hoặc Merchant).
     * Phục vụ truy vấn phân trang chính xác cho sellableOnly=true.
     */
    @Transactional(readOnly = true)
    public List<String> getConfiguredProductIds(String merchantId, String storeId) {
        Set<String> productIds = new LinkedHashSet<>();
        // 1. Merchant Base Prices
        productIds.addAll(merchantBasePriceRepository.findConfiguredProductIdsByMerchantId(merchantId));

        // 2. Store Base Prices (nếu có storeId)
        if (storeId != null && !storeId.isBlank()) {
            productIds.addAll(storeBasePriceRepository.findConfiguredProductIdsByStoreId(merchantId, storeId));
        }

        // 3. Active Scheduled Prices (nửa mở trên TIMESTAMPTZ canonical)
        Instant now = Instant.now();
        LocalDateTime nowLocal = LocalDateTime.ofInstant(
                now, ZoneId.of("Asia/Ho_Chi_Minh"));
        productIds.addAll(scheduledPricingRepository
                .findActiveProductIdsForMerchant(merchantId, now, nowLocal));
        if (storeId != null && !storeId.isBlank()) {
            productIds.addAll(scheduledPricingRepository
                    .findActiveProductIdsForStore(merchantId, storeId, now, nowLocal));
        }

        return new ArrayList<>(productIds);
    }

    // Dot 4 Commit 4: go ham giai gia System base chet (khong caller)
    // de khong con duong fallback System base nao trong giai gia ban
    // (ADR-PRICING-004). Field/repository System base con lai chi phuc vu
    // CRUD gia mau o BasePriceService, DROP o Commit 5 sau Owner UAT.

    private PriceQuoteResponse.PromotionDetails promotionDetails(
            PromotionEvaluationApi.PromotionEvaluationView evaluated) {
        return PriceQuoteResponse.PromotionDetails.builder()
                .promotionId(evaluated.promotionId())
                .promotionVersion(evaluated.promotionVersion())
                .promotionItemId(evaluated.promotionItemId())
                .name(evaluated.promotionName())
                .pricingMethod(evaluated.pricingMethod()).value(evaluated.value())
                .minQuantity(evaluated.minQuantity())
                .unitPriceBefore(evaluated.effectivePrice())
                .unitPriceAfter(evaluated.unitPriceAfterDiscount())
                .unitCode(evaluated.unitCode())
                .nominalDiscount(evaluated.nominalDiscount())
                .appliedDiscount(evaluated.appliedDiscount())
                .cappedByLegalLimit(evaluated.cappedByLegalLimit())
                .concentratedProgram(evaluated.concentratedProgram())
                .applied(true).reason("APPLIED").build();
    }

    /** PRI-04: two effective entries at the same priority level are ambiguous; never pick arbitrarily. */
    static <T> T ambiguousPrice(T first, T second) {
        throw new BusinessException("AMBIGUOUS_PRICE", HttpStatus.CONFLICT);
    }
}
