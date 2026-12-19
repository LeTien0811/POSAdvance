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
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.price.internal.entity.*;
import com.posadvance.platform.price.internal.enums.PromotionScopeType;
import com.posadvance.platform.price.internal.repository.*;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PriceCalculationService {

    private final ScheduledProductPricingRepository scheduledPricingRepository;
    private final StoreProductBasePriceRepository storeBasePriceRepository;
    private final MerchantProductBasePriceRepository merchantBasePriceRepository;
    private final SystemProductBasePriceRepository systemBasePriceRepository;
    @org.springframework.beans.factory.annotation.Value("${posadvance.pricing.stacking-enabled:false}")
    private boolean stackingEnabled;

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

        // 2. Độ phân giải giá 4 tầng tenant theo đơn vị cơ sở (ADR-PRICING-004)
        String baseUnitCode = PricingUnitResolver.normalize(product.unitCode());
        BigDecimal baseUnitPrice = null;
        PriceSource priceSource = null;
        Long priceVersion = null;
        String sourcePriceId = null;

        // Cấp 1: STORE_SCHEDULED
        if (request.getStoreId() != null && !request.getStoreId().isBlank()) {
            Optional<ScheduledProductPricing> storeSchedule = baseUnitCode == null
                    ? Optional.empty()
                    : scheduledPricingRepository.findActiveForStore(
                            merchantId, request.getStoreId(), request.getMerchantProductId(),
                            baseUnitCode, now);
            if (storeSchedule.isPresent()) {
                baseUnitPrice = storeSchedule.get().getBaseSalePrice();
                priceSource = PriceSource.STORE_SCHEDULED;
                priceVersion = storeSchedule.get().getVersion();
                sourcePriceId = storeSchedule.get().getId();
            }
        }

        // Cấp 2: STORE_BASE
        if (baseUnitPrice == null && request.getStoreId() != null && !request.getStoreId().isBlank()) {
            Optional<StoreProductBasePrice> storeBase = baseUnitCode == null
                    ? storeBasePriceRepository.findByMerchantIdAndStoreIdAndMerchantProductIdAndStatus(
                            merchantId, request.getStoreId(), request.getMerchantProductId(), "ACTIVE")
                    : storeBasePriceRepository.findByMerchantIdAndStoreIdAndProductIdAndUnitCodeAndStatus(
                            merchantId, request.getStoreId(), request.getMerchantProductId(),
                            baseUnitCode, "ACTIVE");
            if (storeBase.isPresent()) {
                baseUnitPrice = storeBase.get().getBaseSalePrice();
                priceSource = PriceSource.STORE_BASE;
                priceVersion = storeBase.get().getVersion();
                sourcePriceId = storeBase.get().getId();
            }
        }

        // Cấp 3: MERCHANT_SCHEDULED
        if (baseUnitPrice == null) {
            Optional<ScheduledProductPricing> merchantSchedule = baseUnitCode == null
                    ? Optional.empty()
                    : scheduledPricingRepository.findActiveForMerchant(
                            merchantId, request.getMerchantProductId(), baseUnitCode, now);
            if (merchantSchedule.isPresent()) {
                baseUnitPrice = merchantSchedule.get().getBaseSalePrice();
                priceSource = PriceSource.MERCHANT_SCHEDULED;
                priceVersion = merchantSchedule.get().getVersion();
                sourcePriceId = merchantSchedule.get().getId();
            }
        }

        // Cấp 4: MERCHANT_BASE
        if (baseUnitPrice == null) {
            Optional<MerchantProductBasePrice> merchantBase = baseUnitCode == null
                    ? merchantBasePriceRepository.findByMerchantIdAndMerchantProductIdAndStatus(
                            merchantId, request.getMerchantProductId(), "ACTIVE")
                    : merchantBasePriceRepository.findByMerchantIdAndProductIdAndUnitCodeAndStatus(
                            merchantId, request.getMerchantProductId(), baseUnitCode, "ACTIVE");
            if (merchantBase.isPresent()) {
                baseUnitPrice = merchantBase.get().getBaseSalePrice();
                priceSource = PriceSource.MERCHANT_BASE;
                priceVersion = merchantBase.get().getVersion();
                sourcePriceId = merchantBase.get().getId();
            }
        }

        // Cấp 5: Theo ADR-PRICING-004 Option B (Strict Tenant Isolation), không fallback ngầm về System Base Price.
        // Giá bán lẻ MerchantProduct bắt buộc phải thuộc quyền quản lý của Tenant (Merchant hoặc Store).
        // Nếu không cấp nào thuộc Tenant cấu hình giá -> ném ngoại lệ PRICE_NOT_CONFIGURED (tuyệt đối không trả về 0)
        if (baseUnitPrice == null) {
            throw new BusinessException(
                    "PRICE_NOT_CONFIGURED: Không tìm thấy giá bán hợp lệ cho sản phẩm " + request.getMerchantProductId(),
                    HttpStatus.NOT_FOUND);
        }

        return quote(merchantId,request.getStoreId(),request.getMerchantProductId(),request.getQuantity(),baseUnitPrice,priceSource,priceVersion,sourcePriceId,now);
    }

    /** Pricing-internal evaluation from a persisted frozen base. Never resolves a live base price. */
    @Transactional(readOnly=true)
    public PriceQuoteResponse reevaluateFrozen(PriceQuoteResponse frozen,BigDecimal quantity) {
        if(frozen==null || quantity==null || quantity.signum()<=0 || frozen.getBaseUnitPrice()==null || frozen.getBaseUnitPrice().signum()<0
                || frozen.getPriceSource()==null || frozen.getPriceSource()==PriceSource.SYSTEM_BASE || !"VND".equals(frozen.getCurrencyCode()))
            throw new BusinessException("CART_PRICE_FROZEN_INPUT_INVALID",HttpStatus.CONFLICT);
        return quote(frozen.getMerchantId(),frozen.getStoreId(),frozen.getMerchantProductId(),quantity,frozen.getBaseUnitPrice(),
                frozen.getPriceSource(),frozen.getPriceVersion(),frozen.getSourcePriceId(),LocalDateTime.now());
    }
    private PriceQuoteResponse quote(String merchantId,String storeId,String productId,BigDecimal quantity,
            BigDecimal baseUnitPrice,PriceSource priceSource,Long priceVersion,String sourcePriceId,LocalDateTime now) {
        // 3. Đánh giá Khuyến mãi (Promotions)
        var candidates = resolveActivePromotions(merchantId, storeId,
                List.of(productId), now).getOrDefault(productId, List.of());
        var selected = PromotionSelection.select(baseUnitPrice, quantity, candidates, stackingEnabled);
        BigDecimal unitPriceAfterDiscount = selected.unitPrice();
        List<PriceQuoteResponse.PromotionDetails> details = selected.applied().stream().map(this::promotionDetails).toList();
        PriceQuoteResponse.PromotionDetails bestPromoDetails = details.isEmpty() ? null : details.get(0);

        // 4. Tính toán tổng tiền dòng (Line totals)
        BigDecimal lineSubtotal = baseUnitPrice.multiply(quantity).setScale(2, RoundingMode.HALF_UP);
        BigDecimal lineTotal = unitPriceAfterDiscount.multiply(quantity).setScale(2, RoundingMode.HALF_UP);
        BigDecimal lineDiscountTotal = lineSubtotal.subtract(lineTotal).max(BigDecimal.ZERO);

        return PriceQuoteResponse.builder()
                .merchantId(merchantId)
                .storeId(storeId)
                .merchantProductId(productId)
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
     * Lấy giá hiệu lực hàng loạt cho một Store, áp dụng chính xác thuật toán Fallback 5 cấp (Zero N+1 Query).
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

        // 1. Store Scheduled
        Map<String, ScheduledProductPricing> storeScheduleMap = Collections.emptyMap();
        if (storeId != null && !storeId.isBlank()) {
            List<ScheduledProductPricing> storeSchedules = scheduledPricingRepository
                    .findActiveForStoreBatch(merchantId, storeId, merchantProductIds, now);
            storeScheduleMap = baseUnitRows(storeSchedules, baseUnits(merchantId, merchantProductIds),
                            ScheduledProductPricing::getMerchantProductId,
                            ScheduledProductPricing::getUnitCode).stream()
                    .collect(Collectors.toMap(ScheduledProductPricing::getMerchantProductId, s -> s, PriceCalculationService::ambiguousPrice));
        }

        // 2. Store Base
        Map<String, StoreProductBasePrice> storeBaseMap = Collections.emptyMap();
        if (storeId != null && !storeId.isBlank()) {
            List<StoreProductBasePrice> storeBases = storeBasePriceRepository
                    .findByMerchantIdAndStoreIdAndMerchantProductIdInAndStatus(merchantId, storeId, merchantProductIds, "ACTIVE");
            storeBaseMap = baseUnitRows(storeBases, baseUnits(merchantId, merchantProductIds),
                            StoreProductBasePrice::getMerchantProductId,
                            StoreProductBasePrice::getUnitCode).stream()
                    .collect(Collectors.toMap(StoreProductBasePrice::getMerchantProductId, s -> s, PriceCalculationService::ambiguousPrice));
        }

        // 3. Merchant Scheduled
        List<ScheduledProductPricing> merchantSchedules = scheduledPricingRepository
                .findActiveForMerchantBatch(merchantId, merchantProductIds, now);
        Map<String, ScheduledProductPricing> merchantScheduleMap = baseUnitRows(merchantSchedules,
                        baseUnits(merchantId, merchantProductIds),
                        ScheduledProductPricing::getMerchantProductId,
                        ScheduledProductPricing::getUnitCode).stream()
                .collect(Collectors.toMap(ScheduledProductPricing::getMerchantProductId, s -> s, PriceCalculationService::ambiguousPrice));

        // 4. Merchant Base
        List<MerchantProductBasePrice> merchantBases = merchantBasePriceRepository
                .findByMerchantIdAndMerchantProductIdInAndStatus(merchantId, merchantProductIds, "ACTIVE");
        Map<String, MerchantProductBasePrice> merchantBaseMap = baseUnitRows(merchantBases,
                        baseUnits(merchantId, merchantProductIds),
                        MerchantProductBasePrice::getMerchantProductId,
                        MerchantProductBasePrice::getUnitCode).stream()
                .collect(Collectors.toMap(MerchantProductBasePrice::getMerchantProductId, s -> s, PriceCalculationService::ambiguousPrice));

        // Khuyến mãi hiệu lực cho Batch Store
        Map<String, List<PromotionSelection.Candidate>> promoMap = resolveActivePromotions(merchantId, storeId, merchantProductIds, now);

        Map<String, EffectiveProductPriceDto> result = new HashMap<>();

        for (String pid : merchantProductIds) {
            BigDecimal baseUnitPrice = null;
            PriceSource priceSource = null;
            Long priceVersion = null;
            String sourcePriceId = null;
            String currencyCode = "VND";

            // Cấp 1: STORE_SCHEDULED
            ScheduledProductPricing storeSched = storeScheduleMap.get(pid);
            if (storeSched != null) {
                baseUnitPrice = storeSched.getBaseSalePrice();
                priceSource = PriceSource.STORE_SCHEDULED;
                priceVersion = storeSched.getVersion();
                sourcePriceId = storeSched.getId();
            }

            // Cấp 2: STORE_BASE
            if (baseUnitPrice == null) {
                StoreProductBasePrice storeBase = storeBaseMap.get(pid);
                if (storeBase != null) {
                    baseUnitPrice = storeBase.getBaseSalePrice();
                    priceSource = PriceSource.STORE_BASE;
                    priceVersion = storeBase.getVersion();
                    sourcePriceId = storeBase.getId();
                    if (storeBase.getCurrencyCode() != null) {
                        currencyCode = storeBase.getCurrencyCode();
                    }
                }
            }

            // Cấp 3: MERCHANT_SCHEDULED
            if (baseUnitPrice == null) {
                ScheduledProductPricing merchSched = merchantScheduleMap.get(pid);
                if (merchSched != null) {
                    baseUnitPrice = merchSched.getBaseSalePrice();
                    priceSource = PriceSource.MERCHANT_SCHEDULED;
                    priceVersion = merchSched.getVersion();
                    sourcePriceId = merchSched.getId();
                }
            }

            // Cấp 4: MERCHANT_BASE
            if (baseUnitPrice == null) {
                MerchantProductBasePrice merchBase = merchantBaseMap.get(pid);
                if (merchBase != null) {
                    baseUnitPrice = merchBase.getBaseSalePrice();
                    priceSource = PriceSource.MERCHANT_BASE;
                    priceVersion = merchBase.getVersion();
                    sourcePriceId = merchBase.getId();
                    if (merchBase.getCurrencyCode() != null) {
                        currencyCode = merchBase.getCurrencyCode();
                    }
                }
            }

            // Cấp 5: Theo ADR-PRICING-004 Option B (Strict Tenant Isolation), không fallback về System Base Price.
            if (baseUnitPrice == null) {
                result.put(pid, EffectiveProductPriceDto.builder()
                        .merchantProductId(pid)
                        .baseSalePrice(null)
                        .effectivePrice(null)
                        .priceSource(null)
                        .priceVersion(null)
                        .sourcePriceId(null)
                        .priceConfigured(false)
                        .currencyCode(currencyCode)
                        .hasPromotion(false)
                        .promotionName(null)
                        .build());
            } else {
                PromoMatch promo = bestPromotion(baseUnitPrice, promoMap.getOrDefault(pid, List.of()));
                boolean hasPromo = promo != null;
                String promoName = hasPromo ? promo.promotionName() : null;
                BigDecimal effPrice = hasPromo ? promo.discountedPrice() : baseUnitPrice;

                result.put(pid, EffectiveProductPriceDto.builder()
                        .merchantProductId(pid)
                        .baseSalePrice(baseUnitPrice)
                        .effectivePrice(effPrice)
                        .priceSource(priceSource)
                        .priceVersion(priceVersion)
                        .sourcePriceId(sourcePriceId)
                        .priceConfigured(true)
                        .currencyCode(currencyCode)
                        .hasPromotion(hasPromo)
                        .promotionName(promoName)
                        .build());
            }
        }
        return result;
    }

    /**
     * Lấy giá gốc hàng loạt cho màn hình quản trị toàn chuỗi Merchant (MERCHANT View).
     */
    @Transactional(readOnly = true)
    public Map<String, EffectiveProductPriceDto> getMerchantBatchPrices(
            String merchantId,
            Collection<String> merchantProductIds,
            LocalDateTime atTime) {
        if (merchantProductIds == null || merchantProductIds.isEmpty()) {
            return Collections.emptyMap();
        }
        LocalDateTime now = atTime != null ? atTime : LocalDateTime.now();

        // 1. Merchant Scheduled
        List<ScheduledProductPricing> merchantSchedules = scheduledPricingRepository
                .findActiveForMerchantBatch(merchantId, merchantProductIds, now);
        Map<String, ScheduledProductPricing> merchantScheduleMap = baseUnitRows(merchantSchedules,
                        baseUnits(merchantId, merchantProductIds),
                        ScheduledProductPricing::getMerchantProductId,
                        ScheduledProductPricing::getUnitCode).stream()
                .collect(Collectors.toMap(ScheduledProductPricing::getMerchantProductId, s -> s, PriceCalculationService::ambiguousPrice));

        // 2. Merchant Base
        List<MerchantProductBasePrice> merchantBases = merchantBasePriceRepository
                .findByMerchantIdAndMerchantProductIdInAndStatus(merchantId, merchantProductIds, "ACTIVE");
        Map<String, MerchantProductBasePrice> merchantBaseMap = baseUnitRows(merchantBases,
                        baseUnits(merchantId, merchantProductIds),
                        MerchantProductBasePrice::getMerchantProductId,
                        MerchantProductBasePrice::getUnitCode).stream()
                .collect(Collectors.toMap(MerchantProductBasePrice::getMerchantProductId, s -> s, PriceCalculationService::ambiguousPrice));

        Map<String, EffectiveProductPriceDto> result = new HashMap<>();

        for (String pid : merchantProductIds) {
            BigDecimal baseUnitPrice = null;
            PriceSource priceSource = null;
            Long priceVersion = null;
            String sourcePriceId = null;
            String currencyCode = "VND";

            ScheduledProductPricing merchSched = merchantScheduleMap.get(pid);
            if (merchSched != null) {
                baseUnitPrice = merchSched.getBaseSalePrice();
                priceSource = PriceSource.MERCHANT_SCHEDULED;
                priceVersion = merchSched.getVersion();
                sourcePriceId = merchSched.getId();
            }

            if (baseUnitPrice == null) {
                MerchantProductBasePrice merchBase = merchantBaseMap.get(pid);
                if (merchBase != null) {
                    baseUnitPrice = merchBase.getBaseSalePrice();
                    priceSource = PriceSource.MERCHANT_BASE;
                    priceVersion = merchBase.getVersion();
                    sourcePriceId = merchBase.getId();
                    if (merchBase.getCurrencyCode() != null) {
                        currencyCode = merchBase.getCurrencyCode();
                    }
                }
            }

            if (baseUnitPrice == null) {
                result.put(pid, EffectiveProductPriceDto.builder()
                        .merchantProductId(pid)
                        .baseSalePrice(null)
                        .effectivePrice(null)
                        .priceSource(null)
                        .priceVersion(null)
                        .sourcePriceId(null)
                        .priceConfigured(false)
                        .currencyCode(currencyCode)
                        .build());
            } else {
                result.put(pid, EffectiveProductPriceDto.builder()
                        .merchantProductId(pid)
                        .baseSalePrice(baseUnitPrice)
                        .effectivePrice(baseUnitPrice)
                        .priceSource(priceSource)
                        .priceVersion(priceVersion)
                        .sourcePriceId(sourcePriceId)
                        .priceConfigured(true)
                        .currencyCode(currencyCode)
                        .build());
            }
        }
        return result;
    }

    /**
     * Lấy ma trận giá cho nhiều Store phục vụ Matrix View.
     */
    @Transactional(readOnly = true)
    public Map<String, Map<String, EffectiveProductPriceDto>> getMatrixBatchPrices(
            String merchantId,
            Collection<String> storeIds,
            Collection<String> merchantProductIds,
            LocalDateTime atTime) {
        if (storeIds == null || storeIds.isEmpty() || merchantProductIds == null || merchantProductIds.isEmpty()) {
            return Collections.emptyMap();
        }
        LocalDateTime now = atTime != null ? atTime : LocalDateTime.now();

        List<ScheduledProductPricing> storeSchedules = scheduledPricingRepository
                .findActiveForStoresBatch(merchantId, storeIds, merchantProductIds, now);
        Map<String, Map<String, ScheduledProductPricing>> storeScheduleByStore = new HashMap<>();
        for (ScheduledProductPricing s : baseUnitRows(storeSchedules,
                baseUnits(merchantId, merchantProductIds),
                ScheduledProductPricing::getMerchantProductId,
                ScheduledProductPricing::getUnitCode)) {
            if (storeScheduleByStore.computeIfAbsent(s.getStoreId(), k -> new HashMap<>())
                    .putIfAbsent(s.getMerchantProductId(), s) != null) {
                throw new BusinessException("AMBIGUOUS_PRICE", HttpStatus.CONFLICT);
            }
        }

        List<StoreProductBasePrice> storeBases = storeBasePriceRepository
                .findByMerchantIdAndStoreIdInAndMerchantProductIdInAndStatus(merchantId, storeIds, merchantProductIds, "ACTIVE");
        Map<String, Map<String, StoreProductBasePrice>> storeBaseByStore = new HashMap<>();
        for (StoreProductBasePrice b : baseUnitRows(storeBases,
                baseUnits(merchantId, merchantProductIds),
                StoreProductBasePrice::getMerchantProductId,
                StoreProductBasePrice::getUnitCode)) {
            if (storeBaseByStore.computeIfAbsent(b.getStoreId(), k -> new HashMap<>())
                    .putIfAbsent(b.getMerchantProductId(), b) != null) {
                throw new BusinessException("AMBIGUOUS_PRICE", HttpStatus.CONFLICT);
            }
        }

        List<ScheduledProductPricing> merchantSchedules = scheduledPricingRepository
                .findActiveForMerchantBatch(merchantId, merchantProductIds, now);
        Map<String, ScheduledProductPricing> merchantScheduleMap = baseUnitRows(merchantSchedules,
                        baseUnits(merchantId, merchantProductIds),
                        ScheduledProductPricing::getMerchantProductId,
                        ScheduledProductPricing::getUnitCode).stream()
                .collect(Collectors.toMap(ScheduledProductPricing::getMerchantProductId, s -> s, PriceCalculationService::ambiguousPrice));

        List<MerchantProductBasePrice> merchantBases = merchantBasePriceRepository
                .findByMerchantIdAndMerchantProductIdInAndStatus(merchantId, merchantProductIds, "ACTIVE");
        Map<String, MerchantProductBasePrice> merchantBaseMap = baseUnitRows(merchantBases,
                        baseUnits(merchantId, merchantProductIds),
                        MerchantProductBasePrice::getMerchantProductId,
                        MerchantProductBasePrice::getUnitCode).stream()
                .collect(Collectors.toMap(MerchantProductBasePrice::getMerchantProductId, s -> s, PriceCalculationService::ambiguousPrice));

        Map<String, Map<String, EffectiveProductPriceDto>> matrixResult = new HashMap<>();

        for (String sId : storeIds) {
            Map<String, ScheduledProductPricing> sSchedMap = storeScheduleByStore.getOrDefault(sId, Collections.emptyMap());
            Map<String, StoreProductBasePrice> sBaseMap = storeBaseByStore.getOrDefault(sId, Collections.emptyMap());
            Map<String, EffectiveProductPriceDto> storeProductPrices = new HashMap<>();

            for (String pid : merchantProductIds) {
                BigDecimal baseUnitPrice = null;
                PriceSource priceSource = null;
                Long priceVersion = null;
                String sourcePriceId = null;
                String currencyCode = "VND";

                ScheduledProductPricing storeSched = sSchedMap.get(pid);
                if (storeSched != null) {
                    baseUnitPrice = storeSched.getBaseSalePrice();
                    priceSource = PriceSource.STORE_SCHEDULED;
                    priceVersion = storeSched.getVersion();
                    sourcePriceId = storeSched.getId();
                }

                if (baseUnitPrice == null) {
                    StoreProductBasePrice storeBase = sBaseMap.get(pid);
                    if (storeBase != null) {
                        baseUnitPrice = storeBase.getBaseSalePrice();
                        priceSource = PriceSource.STORE_BASE;
                        priceVersion = storeBase.getVersion();
                        sourcePriceId = storeBase.getId();
                        if (storeBase.getCurrencyCode() != null) {
                            currencyCode = storeBase.getCurrencyCode();
                        }
                    }
                }

                if (baseUnitPrice == null) {
                    ScheduledProductPricing merchSched = merchantScheduleMap.get(pid);
                    if (merchSched != null) {
                        baseUnitPrice = merchSched.getBaseSalePrice();
                        priceSource = PriceSource.MERCHANT_SCHEDULED;
                        priceVersion = merchSched.getVersion();
                        sourcePriceId = merchSched.getId();
                    }
                }

                if (baseUnitPrice == null) {
                    MerchantProductBasePrice merchBase = merchantBaseMap.get(pid);
                    if (merchBase != null) {
                        baseUnitPrice = merchBase.getBaseSalePrice();
                        priceSource = PriceSource.MERCHANT_BASE;
                        priceVersion = merchBase.getVersion();
                        sourcePriceId = merchBase.getId();
                        if (merchBase.getCurrencyCode() != null) {
                            currencyCode = merchBase.getCurrencyCode();
                        }
                    }
                }

                if (baseUnitPrice == null) {
                    storeProductPrices.put(pid, EffectiveProductPriceDto.builder()
                            .merchantProductId(pid)
                            .baseSalePrice(null)
                            .effectivePrice(null)
                            .priceSource(null)
                            .priceVersion(null)
                            .sourcePriceId(null)
                            .priceConfigured(false)
                            .currencyCode(currencyCode)
                            .build());
                } else {
                    storeProductPrices.put(pid, EffectiveProductPriceDto.builder()
                            .merchantProductId(pid)
                            .baseSalePrice(baseUnitPrice)
                            .effectivePrice(baseUnitPrice)
                            .priceSource(priceSource)
                            .priceVersion(priceVersion)
                            .sourcePriceId(sourcePriceId)
                            .priceConfigured(true)
                            .currencyCode(currencyCode)
                            .build());
                }
            }
            matrixResult.put(sId, storeProductPrices);
        }
        return matrixResult;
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

        // 3. Active Scheduled Prices
        LocalDateTime now = LocalDateTime.now();
        productIds.addAll(scheduledPricingRepository.findActiveProductIdsForMerchant(merchantId, now));
        if (storeId != null && !storeId.isBlank()) {
            productIds.addAll(scheduledPricingRepository.findActiveProductIdsForStore(merchantId, storeId, now));
        }

        return new ArrayList<>(productIds);
    }

    private Map<String, SystemProductBasePrice> resolveSystemBasePrices(Collection<String> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            Map<String, ProductSummaryDto> summaryMap = productApi().getProductSummariesByIds(productIds);
            Set<String> templateIds = summaryMap.values().stream()
                    .map(ProductSummaryDto::getSourceTemplateId)
                    .filter(Objects::nonNull)
                    .filter(s -> !s.isBlank())
                    .collect(Collectors.toSet());
            if (templateIds.isEmpty()) {
                return Collections.emptyMap();
            }
            List<SystemProductBasePrice> sysPrices = systemBasePriceRepository.findByProductIdInAndStatus(templateIds, "ACTIVE");
            Map<String, SystemProductBasePrice> priceByTemplateId = sysPrices.stream()
                    .collect(Collectors.toMap(SystemProductBasePrice::getProductId, p -> p, PriceCalculationService::ambiguousPrice));

            Map<String, SystemProductBasePrice> result = new HashMap<>();
            for (Map.Entry<String, ProductSummaryDto> entry : summaryMap.entrySet()) {
                if (entry.getValue().getSourceTemplateId() != null) {
                    SystemProductBasePrice sys = priceByTemplateId.get(entry.getValue().getSourceTemplateId());
                    if (sys != null) {
                        result.put(entry.getKey(), sys);
                    }
                }
            }
            return result;
        } catch (Exception e) {
            log.warn("Không thể tải System Base Price cho danh sách sản phẩm: {}", e.getMessage());
            return Collections.emptyMap();
        }
    }

    private record PromoMatch(BigDecimal discountedPrice, String promotionName) {}


    // Directory prices describe a single unit, not a hypothetical quantity tier.
    private PromoMatch bestPromotion(BigDecimal base, List<PromotionSelection.Candidate> candidates) {
        var result = PromotionSelection.select(base, BigDecimal.ONE, candidates, stackingEnabled);
        return result.applied().isEmpty() ? null : new PromoMatch(result.unitPrice(),
                result.applied().stream().map(a -> a.candidate().promotion().getName()).collect(java.util.stream.Collectors.joining(" + ")));
    }

    private PriceQuoteResponse.PromotionDetails promotionDetails(PromotionSelection.Applied applied) {
        var promo = applied.candidate().promotion();
        var item = applied.candidate().item();
        return PriceQuoteResponse.PromotionDetails.builder()
                .promotionId(promo.getId()).promotionVersion(promo.getVersion())
                .promotionItemId(item.getId()).name(promo.getName())
                .pricingMethod(item.getPricingMethod()).value(item.getValue()).minQuantity(item.getMinQuantity())
                .unitPriceBefore(applied.before()).unitPriceAfter(applied.after())
                .applied(true).reason("APPLIED").build();
    }

    private Map<String, List<PromotionSelection.Candidate>> resolveActivePromotions(String merchantId, String storeId,
            Collection<String> productIds, LocalDateTime now) {
        if (productIds == null || productIds.isEmpty()) return Collections.emptyMap();
        Map<String, Promotion> promos = new HashMap<>();
        for (Promotion p : promotionRepository.findActivePromotions(merchantId, now)) {
            if (p.getScopeType() == PromotionScopeType.MERCHANT
                    || (storeId != null && promotionStoreRepository.existsByPromotionIdAndStoreId(p.getId(), storeId))) {
                promos.put(p.getId(), p);
            }
        }
        if (promos.isEmpty()) return Collections.emptyMap();
        Map<String, List<PromotionSelection.Candidate>> result = new HashMap<>();
        for (PromotionItem item : promotionItemRepository.findByPromotionIdIn(new ArrayList<>(promos.keySet()))) {
            Promotion promo = promos.get(item.getPromotionId());
            if (promo != null && productIds.contains(item.getMerchantProductId())) {
                result.computeIfAbsent(item.getMerchantProductId(), k -> new ArrayList<>())
                        .add(new PromotionSelection.Candidate(promo, item));
            }
        }
        result.values().forEach(items -> items.sort(Comparator.comparing(c -> c.promotion().getId())));
        return result;
    }

    /** PRI-04: two effective entries at the same priority level are ambiguous; never pick arbitrarily. */
    static <T> T ambiguousPrice(T first, T second) {
        throw new BusinessException("AMBIGUOUS_PRICE", HttpStatus.CONFLICT);
    }
}
