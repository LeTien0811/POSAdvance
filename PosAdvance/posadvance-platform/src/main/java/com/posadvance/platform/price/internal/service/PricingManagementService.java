package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.merchant.api.dto.MembershipQueryDto;
import com.posadvance.platform.merchant.api.dto.StoreQueryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.price.api.dto.management.*;
import com.posadvance.platform.price.internal.entity.MerchantProductBasePrice;
import com.posadvance.platform.price.internal.entity.ProductPriceHistory;
import com.posadvance.platform.price.internal.entity.StoreProductBasePrice;
import com.posadvance.platform.price.internal.enums.PriceChangeType;
import com.posadvance.platform.price.internal.enums.PriceScope;
import com.posadvance.platform.price.internal.enums.PricingMode;
import com.posadvance.platform.price.internal.repository.MerchantProductBasePriceRepository;
import com.posadvance.platform.price.internal.repository.ProductPriceHistoryRepository;
import com.posadvance.platform.price.internal.repository.StoreProductBasePriceRepository;
import com.posadvance.platform.product.api.MerchantProductQueryApi;
import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Service quản lý tổng hợp giá bán đa khách thuê (Multi-Tenant Pricing Management).
 * Hỗ trợ Composite Read (Merchant/Store Views), Multi-Store Matrix, Bulk Preview & Commit, và Price History.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PricingManagementService {

    private final MerchantProductQueryApi merchantProductQueryApi;
    private final MerchantQueryApi merchantQueryApi;
    private final CategoryQueryApi categoryQueryApi;
    private final MerchantProductBasePriceRepository merchantProductBasePriceRepository;
    private final StoreProductBasePriceRepository storeProductBasePriceRepository;
    private final ProductPriceHistoryRepository productPriceHistoryRepository;
    private final PriceHistoryService priceHistoryService;
    private final AuthorizationApi authorizationApi;
    private final CurrentActorContextProvider actors;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.posadvance.platform.product.api.UnitOfMeasureApi unitOfMeasureApi;

    // Đợt 4 Commit 1: audit bulk + phân giải đơn vị cơ sở khi ghi.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PricingUnitResolver pricingUnitResolver;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PricingAuditWriter pricingAuditWriter;

    /**
     * Chọn dòng đơn vị cơ sở khi một sản phẩm có nhiều dòng giá đa đơn
     * vị (sau hấp thụ V5_145): màn hình/bulk hiện hữu làm việc với giá
     * cơ sở, không lấy bừa dòng đơn vị phụ. Không biết đơn vị cơ sở
     * thì ưu tiên dòng legacy unit_code NULL, sau đó dòng đầu tiên.
     */
    private static <T> T preferBaseUnit(T current, T candidate, String baseUnit,
                                        java.util.function.Function<T, String> unitOf) {
        if (baseUnit != null) {
            if (baseUnit.equals(unitOf.apply(candidate))) {
                return candidate;
            }
            if (baseUnit.equals(unitOf.apply(current))) {
                return current;
            }
        }
        if (unitOf.apply(current) == null) {
            return current;
        }
        return unitOf.apply(candidate) == null ? candidate : current;
    }

    private static Map<String, String> baseUnitsOf(
            java.util.Collection<ProductSummaryDto> products) {
        Map<String, String> result = new HashMap<>();
        for (ProductSummaryDto product : products) {
            String base = PricingUnitResolver.normalize(product.unitCode());
            if (base != null) {
                result.put(product.productId(), base);
            }
        }
        return result;
    }

    /**
     * Lấy tên Category qua public API của Category module, chỉ cho các Category
     * thuộc phạm vi Merchant hiện tại hoặc Category hệ thống dùng chung.
     *
     * <p>Category ID lấy từ danh sách Product đã lọc theo Merchant, nhưng vẫn
     * kiểm tra quyền truy cập từng ID trước khi đọc tên để không lộ metadata của
     * tenant khác nếu dữ liệu liên kết bị lệch. Category không thuộc phạm vi
     * bị bỏ qua (tên rỗng ở dòng giá) thay vì làm hỏng toàn bộ trang kết quả.
     * Không truy cập entity/repository internal của Category module.
     */
    private Map<String, String> scopedCategoryNames(String merchantId, Collection<String> categoryIds) {
        if (categoryIds == null || categoryIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Set<String> accessibleCategoryIds = new LinkedHashSet<>();
        for (String categoryId : categoryIds) {
            if (categoryId == null || categoryId.isBlank()) {
                continue;
            }
            try {
                categoryQueryApi.validateCategoryAccess(categoryId, merchantId);
                accessibleCategoryIds.add(categoryId);
            } catch (BusinessException inaccessibleCategory) {
                // Bỏ qua Category ngoài phạm vi/không tồn tại: không lộ existence
                // của tenant khác và không chặn các dòng giá hợp lệ còn lại.
            }
        }
        if (accessibleCategoryIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, String> categoryNames = categoryQueryApi.getCategoryNames(accessibleCategoryIds);
        return categoryNames == null ? Collections.emptyMap() : categoryNames;
    }

    // =========================================================================
    // 1. COMPOSITE PRICING READ API (Merchant & Store Views)
    // =========================================================================

    @Transactional(readOnly = true)
    public Page<PricingRowDto> getPrices(
            PricingView view,
            String storeId,
            String scope,
            String categoryId,
            String status,
            String keyword,
            Pageable pageable) {

        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();

        if (view == PricingView.STORE) {
            if (storeId == null || storeId.isBlank()) {
                throw new BusinessException("storeId là bắt buộc khi xem bảng giá theo Cửa hàng", HttpStatus.BAD_REQUEST);
            }
            validateStoreAccess(merchantId, membershipId, storeId);
        }

        Page<ProductSummaryDto> pagedProducts = merchantProductQueryApi.searchProductsForPricing(
                merchantId, storeId, scope, categoryId, status, keyword, pageable);

        if (pagedProducts.isEmpty()) {
            return Page.empty(pageable);
        }

        List<String> productIds = pagedProducts.getContent().stream()
                .map(ProductSummaryDto::productId)
                .toList();

        // 1. Batch Categories
        Set<String> categoryIds = pagedProducts.getContent().stream()
                .map(ProductSummaryDto::categoryId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, String> categoryNames = scopedCategoryNames(merchantId, categoryIds);

        // 2. Batch Merchant Base Prices (dòng đơn vị cơ sở)
        Map<String, String> baseUnits = baseUnitsOf(pagedProducts.getContent());
        Map<String, MerchantProductBasePrice> merchantPriceMap = merchantProductBasePriceRepository
                .findByMerchantIdAndMerchantProductIdIn(merchantId, productIds).stream()
                .collect(Collectors.toMap(MerchantProductBasePrice::getMerchantProductId, Function.identity(),
                        (a, b) -> preferBaseUnit(a, b, baseUnits.get(a.getMerchantProductId()),
                                MerchantProductBasePrice::getUnitCode)));

        // 3. Batch Store Override Prices
        Map<String, StoreProductBasePrice> storePriceMap = (view == PricingView.STORE)
                ? storeProductBasePriceRepository.findByMerchantIdAndStoreIdAndMerchantProductIdInAndStatus(merchantId, storeId, productIds, "ACTIVE").stream()
                        .collect(Collectors.toMap(StoreProductBasePrice::getMerchantProductId, Function.identity(),
                                (a, b) -> preferBaseUnit(a, b, baseUnits.get(a.getMerchantProductId()),
                                        StoreProductBasePrice::getUnitCode)))
                : Collections.emptyMap();

        // Nạp batch danh sách đơn vị bán + giá tường minh theo từng quy cách (CP-02).
        Map<String, List<com.posadvance.platform.product.api.UnitOfMeasureApi.SellingUnitOptionDto>> sellingUnitsMap = Collections.emptyMap();
        if (unitOfMeasureApi != null && !productIds.isEmpty()) {
            Map<String, com.posadvance.platform.product.api.UnitOfMeasureApi.BaseUnitPriceInput> baseInputs = new HashMap<>();
            for (ProductSummaryDto p : pagedProducts.getContent()) {
                MerchantProductBasePrice mp = merchantPriceMap.get(p.productId());
                StoreProductBasePrice sp = storePriceMap.get(p.productId());
                boolean mismatch = view == PricingView.STORE && p.storeId() != null && !p.storeId().equals(storeId);
                BigDecimal eff = mismatch ? null
                        : (view == PricingView.STORE ? (sp != null ? sp.getBaseSalePrice() : (mp != null ? mp.getBaseSalePrice() : null))
                                : (mp != null ? mp.getBaseSalePrice() : null));
                baseInputs.put(p.productId(), new com.posadvance.platform.product.api.UnitOfMeasureApi.BaseUnitPriceInput(
                        p.unitCode(), eff, "VND"));
            }
            sellingUnitsMap = unitOfMeasureApi.listSellingUnitOptionsBatch(
                    merchantId, view == PricingView.STORE ? storeId : null, baseInputs);
        }
        final var resolvedSellingUnitsMap = sellingUnitsMap;

        return pagedProducts.map(p -> {
            String catName = p.categoryId() != null ? categoryNames.getOrDefault(p.categoryId(), "") : "";
            MerchantProductBasePrice mPrice = merchantPriceMap.get(p.productId());
            StoreProductBasePrice sPrice = storePriceMap.get(p.productId());

            BigDecimal mBasePrice = (mPrice != null) ? mPrice.getBaseSalePrice() : null;
            BigDecimal sBasePrice = (sPrice != null) ? sPrice.getBaseSalePrice() : null;

            BigDecimal effectivePrice;
            String priceSource;
            boolean hasOverride;
            String priceStatus;
            LocalDateTime priceUpdatedAt;

            String resolvedStoreId = p.storeId();

            if (view == PricingView.STORE) {
                boolean storeRestrictionMismatch = p.storeId() != null && !p.storeId().equals(storeId);
                if (storeRestrictionMismatch) {
                    // Fail-closed: sản phẩm bị giới hạn cho Store khác không được bán hoặc lấy giá tại Store hiện tại.
                    resolvedStoreId = p.storeId();
                    effectivePrice = null;
                    hasOverride = false;
                    priceSource = "STORE_SCOPE_MISMATCH";
                    priceStatus = null;
                    priceUpdatedAt = null;
                } else {
                    resolvedStoreId = storeId;
                    if (sPrice != null) {
                        effectivePrice = sBasePrice;
                        hasOverride = true;
                        priceSource = "STORE_OVERRIDE";
                        priceStatus = sPrice.getStatus();
                        priceUpdatedAt = sPrice.getUpdatedAt();
                    } else if (mPrice != null) {
                        effectivePrice = mBasePrice;
                        hasOverride = false;
                        priceSource = "MERCHANT_BASE";
                        priceStatus = mPrice.getStatus();
                        priceUpdatedAt = mPrice.getUpdatedAt();
                    } else {
                        effectivePrice = null;
                        hasOverride = false;
                        priceSource = "NONE";
                        priceStatus = null;
                        priceUpdatedAt = null;
                    }
                }
            } else {
                effectivePrice = mBasePrice;
                hasOverride = false;
                priceSource = (mBasePrice != null) ? "MERCHANT_BASE" : "NONE";
                priceStatus = (mPrice != null) ? mPrice.getStatus() : null;
                priceUpdatedAt = (mPrice != null) ? mPrice.getUpdatedAt() : null;
            }

            return new PricingRowDto(
                    p.productId(),
                    p.name(),
                    p.sku(),
                    p.unitCode(),
                    p.categoryId(),
                    catName,
                    resolvedStoreId,
                    p.isActive() ? "ACTIVE" : "INACTIVE",
                    mBasePrice,
                    sBasePrice,
                    effectivePrice,
                    "VND",
                    priceSource,
                    hasOverride,
                    priceStatus,
                    priceUpdatedAt,
                    p.storeId(),
                    p.productKind(),
                    p.trackInventory(),
                    p.vatClassification(),
                    resolvedSellingUnitsMap.getOrDefault(p.productId(), List.of())
            );
        });
    }

    // =========================================================================
    // 2. MULTI-STORE PRICE MATRIX (Max 10 Stores)
    // =========================================================================

    @Transactional(readOnly = true)
    public Page<PriceMatrixRowDto> getPriceMatrix(
            List<String> storeIds,
            String categoryId,
            String keyword,
            Pageable pageable) {

        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();

        if (storeIds == null || storeIds.isEmpty()) {
            throw new BusinessException("Danh sách storeIds không được để trống", HttpStatus.BAD_REQUEST);
        }
        if (storeIds.size() > 10) {
            throw new BusinessException("Chỉ được phép so sánh tối đa 10 cửa hàng trong Price Matrix", HttpStatus.BAD_REQUEST);
        }

        // Validate access
        for (String sid : storeIds) {
            validateStoreAccess(merchantId, membershipId, sid);
        }

        Map<String, String> storeNames = new HashMap<>();
        for (String sid : storeIds) {
            merchantQueryApi.findStoreById(sid).ifPresent(s -> storeNames.put(s.storeId(), s.storeName()));
        }

        Page<ProductSummaryDto> pagedProducts = merchantProductQueryApi.searchProductsForPricing(
                merchantId, null, null, categoryId, null, keyword, pageable);

        if (pagedProducts.isEmpty()) {
            return Page.empty(pageable);
        }

        List<String> productIds = pagedProducts.getContent().stream()
                .map(ProductSummaryDto::productId)
                .toList();

        // 1. Batch Categories
        Set<String> categoryIds = pagedProducts.getContent().stream()
                .map(ProductSummaryDto::categoryId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, String> categoryNames = scopedCategoryNames(merchantId, categoryIds);

        // 2. Batch Merchant Prices (dòng đơn vị cơ sở)
        Map<String, String> baseUnits = baseUnitsOf(pagedProducts.getContent());
        Map<String, MerchantProductBasePrice> merchantPriceMap = merchantProductBasePriceRepository
                .findByMerchantIdAndMerchantProductIdIn(merchantId, productIds).stream()
                .collect(Collectors.toMap(MerchantProductBasePrice::getMerchantProductId, Function.identity(),
                        (a, b) -> preferBaseUnit(a, b, baseUnits.get(a.getMerchantProductId()),
                                MerchantProductBasePrice::getUnitCode)));

        // 3. Batch Store Override Prices across all requested stores
        List<StoreProductBasePrice> storePrices = storeProductBasePriceRepository
                .findByMerchantIdAndStoreIdInAndMerchantProductIdInAndStatus(merchantId, storeIds, productIds, "ACTIVE");

        Map<String, StoreProductBasePrice> storePriceKeyMap = storePrices.stream()
                .collect(Collectors.toMap(sp -> sp.getMerchantProductId() + "_" + sp.getStoreId(), Function.identity(),
                        (a, b) -> preferBaseUnit(a, b, baseUnits.get(a.getMerchantProductId()),
                                StoreProductBasePrice::getUnitCode)));

        return pagedProducts.map(p -> {
            String catName = p.categoryId() != null ? categoryNames.getOrDefault(p.categoryId(), "") : "";
            MerchantProductBasePrice mPrice = merchantPriceMap.get(p.productId());
            BigDecimal mBasePrice = (mPrice != null) ? mPrice.getBaseSalePrice() : null;

            Map<String, StorePriceCellDto> cellMap = new LinkedHashMap<>();
            for (String sid : storeIds) {
                String sName = storeNames.getOrDefault(sid, sid);
                // Check scope invariant
                if (p.storeId() != null && !p.storeId().equals(sid)) {
                    cellMap.put(sid, new StorePriceCellDto(sid, sName, null, false, "NOT_APPLICABLE", "INACTIVE"));
                    continue;
                }

                StoreProductBasePrice sp = storePriceKeyMap.get(p.productId() + "_" + sid);
                if (sp != null) {
                    cellMap.put(sid, new StorePriceCellDto(sid, sName, sp.getBaseSalePrice(), true, "STORE_OVERRIDE", sp.getStatus()));
                } else if (mBasePrice != null) {
                    cellMap.put(sid, new StorePriceCellDto(sid, sName, mBasePrice, false, "MERCHANT_BASE", "ACTIVE"));
                } else {
                    cellMap.put(sid, new StorePriceCellDto(sid, sName, null, false, "NOT_CONFIGURED", null));
                }
            }

            return new PriceMatrixRowDto(
                    p.productId(),
                    p.name(),
                    p.sku(),
                    p.unitCode(),
                    p.categoryId(),
                    catName,
                    p.storeId(),
                    mBasePrice,
                    cellMap
            );
        });
    }

    // =========================================================================
    // 3. BULK PRICE OPERATIONS (Preview & Commit with All-Or-Nothing semantics)
    // =========================================================================

    @Transactional(readOnly = true)
    public BulkPricePreviewResponse previewBulkAdjustment(BulkPriceAdjustmentRequest request) {
        CurrentActorContext actor = requireBulkAuthority(request);
        return calculateBulkPreview(request, actor.merchantId());
    }

    private BulkPricePreviewResponse calculateBulkPreview(BulkPriceAdjustmentRequest request, String merchantId) {
        boolean isStoreScope = "STORE".equalsIgnoreCase(request.scope());
        Map<String, ProductSummaryDto> productMap = merchantProductQueryApi.getProductSummariesByIds(request.productIds());

        // Batch fetch existing prices (bulk hiện hữu chỉnh giá đơn vị cơ sở)
        Map<String, String> baseUnits = baseUnitsOf(productMap.values());
        Map<String, MerchantProductBasePrice> merchantPrices = merchantProductBasePriceRepository
                .findByMerchantIdAndMerchantProductIdIn(merchantId, request.productIds()).stream()
                .collect(Collectors.toMap(MerchantProductBasePrice::getMerchantProductId, Function.identity(),
                        (a, b) -> preferBaseUnit(a, b, baseUnits.get(a.getMerchantProductId()),
                                MerchantProductBasePrice::getUnitCode)));

        Map<String, StoreProductBasePrice> storePrices = isStoreScope
                ? storeProductBasePriceRepository.findByMerchantIdAndStoreIdAndMerchantProductIdInAndStatus(
                        merchantId, request.storeId(), request.productIds(), "ACTIVE").stream()
                        .collect(Collectors.toMap(StoreProductBasePrice::getMerchantProductId, Function.identity(),
                                (a, b) -> preferBaseUnit(a, b, baseUnits.get(a.getMerchantProductId()),
                                        StoreProductBasePrice::getUnitCode)))
                : Collections.emptyMap();

        List<BulkPriceItemPreviewDto> items = new ArrayList<>();
        int validCount = 0;
        int invalidCount = 0;

        for (String pid : request.productIds()) {
            ProductSummaryDto prod = productMap.get(pid);
            if (prod == null || !merchantId.equals(prod.merchantId()) || !pid.equals(prod.productId())) {
                items.add(new BulkPriceItemPreviewDto(pid, "Không tìm thấy", "", null, null, null, null, false, "Sản phẩm không tồn tại"));
                invalidCount++;
                continue;
            }

            // Scope invariant check
            if (prod.storeId() != null) {
                if (!isStoreScope || !prod.storeId().equals(request.storeId())) {
                    items.add(new BulkPriceItemPreviewDto(pid, prod.name(), prod.sku(), null, null, null, null, false,
                            "Sản phẩm thuộc riêng Store " + prod.storeId() + ", không thể cấu hình ở phạm vi này"));
                    invalidCount++;
                    continue;
                }
            }

            // Resolve current price
            BigDecimal currentPrice = null;
            if (isStoreScope) {
                StoreProductBasePrice sp = storePrices.get(pid);
                if (sp != null) {
                    currentPrice = sp.getBaseSalePrice();
                } else {
                    MerchantProductBasePrice mp = merchantPrices.get(pid);
                    if (mp != null) currentPrice = mp.getBaseSalePrice();
                }
            } else {
                MerchantProductBasePrice mp = merchantPrices.get(pid);
                if (mp != null) currentPrice = mp.getBaseSalePrice();
            }

            if (currentPrice == null && request.adjustmentType() != BulkAdjustmentType.SET_FIXED_PRICE) {
                items.add(new BulkPriceItemPreviewDto(pid, prod.name(), prod.sku(), null, null, null, null, false,
                        "Sản phẩm chưa có giá gốc, chỉ có thể dùng thiết lập giá cố định (SET_FIXED_PRICE)"));
                invalidCount++;
                continue;
            }

            BigDecimal newPrice = calculateNewPrice(currentPrice, request.adjustmentType(), request.adjustmentValue(), request.roundingMode());

            if (newPrice == null || newPrice.compareTo(BigDecimal.ZERO) <= 0) {
                items.add(new BulkPriceItemPreviewDto(pid, prod.name(), prod.sku(), currentPrice, newPrice, null, null, false,
                        "Giá mới tính toán (" + newPrice + ") phải lớn hơn 0"));
                invalidCount++;
                continue;
            }

            BigDecimal diffAmount = (currentPrice != null) ? newPrice.subtract(currentPrice) : BigDecimal.ZERO;
            BigDecimal diffPercent = (currentPrice != null && currentPrice.compareTo(BigDecimal.ZERO) > 0)
                    ? diffAmount.divide(currentPrice, 4, RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100)).setScale(2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;

            items.add(new BulkPriceItemPreviewDto(pid, prod.name(), prod.sku(), currentPrice, newPrice, diffAmount, diffPercent, true, null));
            validCount++;
        }

        return new BulkPricePreviewResponse(items.size(), validCount, invalidCount, items);
    }

    @Transactional(rollbackFor = Exception.class)
    public BulkPriceCommitResponse commitBulkAdjustment(BulkPriceAdjustmentRequest request) {
        CurrentActorContext actor = requireBulkAuthority(request);
        String merchantId = actor.merchantId();
        String membershipId = actor.membershipId();
        BulkPricePreviewResponse preview = calculateBulkPreview(request, merchantId);
        if (preview.invalidCount() > 0) {
            throw new BusinessException("Thao tác hàng loạt thất bại: Có " + preview.invalidCount() + " sản phẩm không hợp lệ", HttpStatus.BAD_REQUEST);
        }

        // Retain the post-preview authority check, now fail-closed and bound to the same actor/target.
        if (!actor.equals(requireBulkAuthority(request))) {
            throw bulkAccessDenied();
        }

        boolean isStoreScope = "STORE".equalsIgnoreCase(request.scope());
        Map<String, ProductSummaryDto> productMap =
                merchantProductQueryApi.getProductSummariesByIds(request.productIds());

        for (BulkPriceItemPreviewDto item : preview.items().stream()
                .sorted(java.util.Comparator.comparing(BulkPriceItemPreviewDto::productId)).toList()) {
            ProductSummaryDto summary = productMap.get(item.productId());
            String unitCode = pricingUnitResolver != null
                    ? pricingUnitResolver.resolveUnitCode(merchantId, item.productId(), null,
                            summary != null ? summary.unitCode() : null)
                    : PricingUnitResolver.normalize(summary != null ? summary.unitCode() : null);
            if (unitCode == null) {
                throw new BusinessException(
                        "PRICE_BASE_UNIT_UNRESOLVED: Không xác định được đơn vị cơ sở của sản phẩm "
                                + item.productId(), HttpStatus.BAD_REQUEST);
            }
            if (isStoreScope) {
                Optional<StoreProductBasePrice> existing = storeProductBasePriceRepository
                        .findByMerchantIdAndStoreIdAndProductIdAndUnitCode(
                                merchantId, request.storeId(), item.productId(), unitCode);
                StoreProductBasePrice priceEntity;
                if (existing.isPresent()) {
                    priceEntity = existing.get();
                    priceEntity.setProductId(item.productId());
                    priceEntity.setUnitCode(unitCode);
                    priceEntity.setBaseSalePrice(item.newPrice());
                    priceEntity.setStatus("ACTIVE");
                    priceEntity.setUpdatedByMembershipId(membershipId);
                } else {
                    priceEntity = StoreProductBasePrice.builder()
                            .merchantId(merchantId)
                            .storeId(request.storeId())
                            .merchantProductId(item.productId())
                            .productId(item.productId())
                            .unitCode(unitCode)
                            .baseSalePrice(item.newPrice())
                            .currencyCode("VND")
                            .status("ACTIVE")
                            .updatedByMembershipId(membershipId)
                            .build();
                }
                storeProductBasePriceRepository.save(priceEntity);
                if (pricingAuditWriter != null) {
                    pricingAuditWriter.record(merchantId, request.storeId(), item.productId(),
                            unitCode, "STORE_BASE", "BULK", membershipId, item.currentPrice(),
                            item.newPrice(), "VND", null, null, request.reason());
                }

                // Audit Trail
                priceHistoryService.recordHistory(
                        PriceScope.STORE_PRODUCT,
                        null,
                        merchantId,
                        request.storeId(),
                        item.productId(),
                        priceEntity.getId(),
                        PriceChangeType.BULK_UPDATE,
                        item.currentPrice(),
                        item.newPrice(),
                        null,
                        null,
                        null,
                        null,
                        request.reason() != null && !request.reason().isBlank() ? request.reason() : "Cập nhật giá hàng loạt tại Store " + request.storeId(),
                        membershipId,
                        LocalDateTime.now()
                );
            } else {
                Optional<MerchantProductBasePrice> existing = merchantProductBasePriceRepository
                        .findByMerchantIdAndProductIdAndUnitCode(merchantId, item.productId(), unitCode);
                MerchantProductBasePrice priceEntity;
                if (existing.isPresent()) {
                    priceEntity = existing.get();
                    priceEntity.setProductId(item.productId());
                    priceEntity.setUnitCode(unitCode);
                    priceEntity.setBaseSalePrice(item.newPrice());
                    priceEntity.setStatus("ACTIVE");
                    priceEntity.setUpdatedByMembershipId(membershipId);
                } else {
                    priceEntity = MerchantProductBasePrice.builder()
                            .merchantId(merchantId)
                            .merchantProductId(item.productId())
                            .productId(item.productId())
                            .unitCode(unitCode)
                            .baseSalePrice(item.newPrice())
                            .currencyCode("VND")
                            .pricingMode(PricingMode.MANUAL)
                            .status("ACTIVE")
                            .updatedByMembershipId(membershipId)
                            .build();
                }
                merchantProductBasePriceRepository.save(priceEntity);
                if (pricingAuditWriter != null) {
                    pricingAuditWriter.record(merchantId, null, item.productId(),
                            unitCode, "MERCHANT_BASE", "BULK", membershipId, item.currentPrice(),
                            item.newPrice(), "VND", null, null, request.reason());
                }

                // Audit Trail
                priceHistoryService.recordHistory(
                        PriceScope.MERCHANT_PRODUCT,
                        null,
                        merchantId,
                        null,
                        item.productId(),
                        priceEntity.getId(),
                        PriceChangeType.BULK_UPDATE,
                        item.currentPrice(),
                        item.newPrice(),
                        null,
                        null,
                        null,
                        null,
                        request.reason() != null && !request.reason().isBlank() ? request.reason() : "Cập nhật giá hàng loạt Merchant",
                        membershipId,
                        LocalDateTime.now()
                );
            }
        }

        log.info("Merchant {} thực hiện cập nhật giá hàng loạt {} sản phẩm thành công, scope={}",
                merchantId, preview.items().size(), request.scope());

        return new BulkPriceCommitResponse(
                preview.items().size(),
                LocalDateTime.now(),
                "SUCCESS",
                "Đã cập nhật thành công " + preview.items().size() + " giá sản phẩm."
        );
    }

    private CurrentActorContext requireBulkAuthority(BulkPriceAdjustmentRequest request) {
        if (request == null || !("MERCHANT".equalsIgnoreCase(request.scope()) || "STORE".equalsIgnoreCase(request.scope()))
                || request.productIds() == null || request.productIds().isEmpty()
                || request.productIds().stream().anyMatch(id -> id == null || id.isBlank())
                || new java.util.HashSet<>(request.productIds()).size() != request.productIds().size()
                || request.adjustmentType() == null || request.adjustmentValue() == null
                || request.adjustmentValue().signum() <= 0) {
            throw new BusinessException("Yêu cầu cập nhật giá hàng loạt không hợp lệ", HttpStatus.BAD_REQUEST);
        }
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw bulkAccessDenied();
        }
        try {
            CurrentActorContext actor = actors.current();
            if (actor == null || blank(actor.keycloakUserId()) || blank(actor.membershipId())
                    || blank(actor.merchantId()) || blank(actor.membershipType()) || authorizationApi == null) {
                throw bulkAccessDenied();
            }
            boolean storeScope = "STORE".equalsIgnoreCase(request.scope());
            String storeId = storeScope ? request.storeId() : null;
            if (storeScope) {
                if (blank(storeId) || !merchantQueryApi.isStoreActive(actor.merchantId(), storeId)) {
                    throw bulkAccessDenied();
                }
                var access = authorizationApi.checkStoreAccess(actor.keycloakUserId(), storeId);
                if (access == null || !access.allowed()) throw bulkAccessDenied();
            }
            String permission = CatalogPermissions.BULK_PRICE_MANAGEMENT;
            var decision = authorizationApi.authorize(permission, "PRICE", null, actor.merchantId(), storeId);
            if (decision == null || !decision.allowed()
                    || !actor.merchantId().equals(decision.merchantId())
                    || !actor.membershipId().equals(decision.membershipId())
                    || !actor.membershipType().equals(decision.membershipType())) {
                throw bulkAccessDenied();
            }
            return actor;
        } catch (RuntimeException ex) {
            throw bulkAccessDenied();
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static BusinessException bulkAccessDenied() {
        return new BusinessException("Không có quyền cập nhật giá trong phạm vi này", HttpStatus.FORBIDDEN);
    }

    // =========================================================================
    // 4. PRICE HISTORY READ API (Hydrated with Product & Store context)
    // =========================================================================

    @Transactional(readOnly = true)
    public Page<PriceHistoryDetailDto> getPriceHistory(
            String productId,
            String storeId,
            PriceScope priceScope,
            PriceChangeType changeType,
            LocalDateTime fromDate,
            LocalDateTime toDate,
            Pageable pageable) {

        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();

        if (storeId != null && !storeId.isBlank()) {
            validateStoreAccess(merchantId, membershipId, storeId);
        }

        Page<ProductPriceHistory> historyPage = productPriceHistoryRepository.searchHistory(
                merchantId, storeId, productId, null, priceScope, changeType, fromDate, toDate, pageable);

        if (historyPage.isEmpty()) {
            return Page.empty(pageable);
        }

        // 1. Batch Product Summaries
        Set<String> productIds = historyPage.getContent().stream()
                .map(h -> h.getMerchantProductId() != null ? h.getMerchantProductId() : h.getProductId())
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<String, ProductSummaryDto> productMap = productIds.isEmpty() ? Collections.emptyMap() :
                merchantProductQueryApi.getProductSummariesByIds(productIds);

        // 2. Batch Store Names (Zero N+1)
        Set<String> storeIds = historyPage.getContent().stream()
                .map(ProductPriceHistory::getStoreId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<String, StoreQueryDto> storeMap = storeIds.isEmpty() ? Collections.emptyMap() :
                merchantQueryApi.findStoresByIds(storeIds);

        // 3. Batch Membership Names (Zero N+1)
        Set<String> membershipIds = historyPage.getContent().stream()
                .map(ProductPriceHistory::getChangedByMembershipId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<String, MembershipQueryDto> membershipMap = membershipIds.isEmpty() ? Collections.emptyMap() :
                merchantQueryApi.findMembershipsByIds(membershipIds);

        return historyPage.map(h -> {
            String pid = h.getMerchantProductId() != null ? h.getMerchantProductId() : h.getProductId();
            ProductSummaryDto prod = pid != null ? productMap.get(pid) : null;
            String prodName = prod != null ? prod.name() : (pid != null ? "SP: " + pid : "-");
            String sku = prod != null ? prod.sku() : "-";

            String storeName = h.getStoreId() != null
                    ? (storeMap.containsKey(h.getStoreId()) ? storeMap.get(h.getStoreId()).storeName() : h.getStoreId())
                    : "Toàn chuỗi (Merchant)";
            String changerName = h.getChangedByMembershipId() != null
                    ? (membershipMap.containsKey(h.getChangedByMembershipId()) ? membershipMap.get(h.getChangedByMembershipId()).membershipType() : h.getChangedByMembershipId())
                    : "Hệ thống";

            BigDecimal oldPrice = h.getOldPrice();
            BigDecimal newPrice = h.getNewPrice();
            BigDecimal diff = (newPrice != null && oldPrice != null) ? newPrice.subtract(oldPrice) : null;

            return new PriceHistoryDetailDto(
                    h.getId(),
                    h.getPriceScope(),
                    pid,
                    prodName,
                    sku,
                    h.getStoreId(),
                    storeName,
                    h.getChangeType(),
                    oldPrice,
                    newPrice,
                    diff,
                    h.getReason(),
                    h.getChangedByMembershipId(),
                    changerName,
                    h.getEffectiveAt(),
                    h.getCreatedAt()
            );
        });
    }

    // =========================================================================
    // HELPER METHODS
    // =========================================================================

    private BigDecimal applyRounding(BigDecimal price, BulkRoundingMode mode) {
        if (price == null || mode == null || mode == BulkRoundingMode.NONE) {
            return price != null ? price.setScale(2, RoundingMode.HALF_UP) : null;
        }
        long roundUnit;
        switch (mode) {
            case ROUND_TO_100 -> roundUnit = 100L;
            case ROUND_TO_500 -> roundUnit = 500L;
            case ROUND_TO_1000 -> roundUnit = 1000L;
            default -> { return price.setScale(2, RoundingMode.HALF_UP); }
        }
        BigDecimal unit = BigDecimal.valueOf(roundUnit);
        BigDecimal divided = price.divide(unit, 0, RoundingMode.HALF_UP);
        return divided.multiply(unit).setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal calculateNewPrice(BigDecimal currentPrice, BulkAdjustmentType type, BigDecimal value, BulkRoundingMode roundingMode) {
        BigDecimal calculated;
        switch (type) {
            case SET_FIXED_PRICE -> calculated = value;
            case PERCENTAGE_INCREASE -> {
                if (currentPrice == null) return null;
                BigDecimal multiplier = BigDecimal.ONE.add(value.divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP));
                calculated = currentPrice.multiply(multiplier);
            }
            case PERCENTAGE_DECREASE -> {
                if (currentPrice == null) return null;
                BigDecimal multiplier = BigDecimal.ONE.subtract(value.divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP));
                calculated = currentPrice.multiply(multiplier);
            }
            case FIXED_AMOUNT_INCREASE -> {
                if (currentPrice == null) return null;
                calculated = currentPrice.add(value);
            }
            case FIXED_AMOUNT_DECREASE -> {
                if (currentPrice == null) return null;
                calculated = currentPrice.subtract(value);
            }
            default -> throw new IllegalArgumentException("Loại điều chỉnh giá không hợp lệ: " + type);
        }
        return applyRounding(calculated, roundingMode);
    }

    private void validateStoreAccess(String merchantId, String membershipId, String storeId) {
        if (storeId == null || storeId.isBlank()) {
            throw new BusinessException("Mã định danh Store không được để trống", HttpStatus.BAD_REQUEST);
        }
        if (!merchantQueryApi.isStoreActive(merchantId, storeId)) {
            throw new BusinessException("Store '" + storeId + "' không tồn tại hoặc không thuộc Merchant của bạn", HttpStatus.FORBIDDEN);
        }
        if (!SecurityUtils.isMerchantOwner() && !SecurityUtils.isGroupOwner() && !SecurityUtils.isSystemAdmin()) {
            if (!merchantQueryApi.isStoreAssignedAndActive(membershipId, storeId)) {
                throw new BusinessException("Bạn không có quyền quản trị giá tại Store '" + storeId + "'", HttpStatus.FORBIDDEN);
            }
        }
    }
}
