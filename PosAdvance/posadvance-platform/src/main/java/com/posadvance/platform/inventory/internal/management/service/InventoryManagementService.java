package com.posadvance.platform.inventory.internal.management.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryBalance;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryBalanceRepository;
import com.posadvance.platform.inventory.internal.management.dto.*;
import com.posadvance.platform.merchant.api.dto.StoreQueryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.product.api.MerchantProductQueryApi;
import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.product.api.spi.CategoryLookupSpi;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Service quản lý tổng hợp Tồn kho Đa khách thuê (Multi-Tenant Inventory
 * Management).
 * Cung cấp Composite Read API cho Merchant Inventory Overview, Store Inventory
 * Overview,
 * Multi-Store Inventory Matrix (tối đa 10 cửa hàng) và Cảnh báo tồn kho tối
 * thiểu.
 * Tuân thủ nghiêm ngặt Zero N+1 query, Field-Level Cost Security và Module
 * Boundary Architecture.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryManagementService {

    private final MerchantProductQueryApi merchantProductQueryApi;
    private final CategoryQueryApi categoryQueryApi;
    private final MerchantQueryApi merchantQueryApi;
    private final InventoryBalanceRepository inventoryBalanceRepository;
    private final AuthorizationApi authorizationApi;

    // =========================================================================
    // 1. COMPOSITE INVENTORY BALANCES READ API (Merchant & Store Views)
    // =========================================================================

    @Transactional(readOnly = true)
    public Page<InventoryRowDto> getInventoryBalances(
            InventoryView view,
            String storeId,
            String scope,
            String categoryId,
            String status,
            String keyword,
            Pageable pageable) {

        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();

        boolean isStoreView = (view == InventoryView.STORE || view == InventoryView.STORE_BALANCE_DETAIL);

        if (isStoreView) {
            if (storeId == null || storeId.isBlank()) {
                throw new BusinessException("storeId là bắt buộc đối với góc nhìn Cửa hàng (STORE view)",
                        HttpStatus.BAD_REQUEST);
            }
            validateStoreAccess(merchantId, membershipId, storeId);
        }

        boolean hasCostPermission = canViewCost(merchantId, isStoreView ? storeId : null);

        // 1. Tra cứu danh sách sản phẩm với phân trang
        String queryStoreId = isStoreView ? storeId : null;
        Page<ProductSummaryDto> productPage = merchantProductQueryApi.searchProductsForPricing(
                merchantId, queryStoreId, scope, categoryId, status, keyword, pageable);

        if (productPage.isEmpty()) {
            return Page.empty(pageable);
        }

        List<ProductSummaryDto> products = productPage.getContent();
        Set<String> productIds = products.stream().map(ProductSummaryDto::productId).collect(Collectors.toSet());

        // 2. Batch lấy thông tin Danh mục (Zero N+1)
        Set<String> categoryIds = products.stream()
                .map(ProductSummaryDto::categoryId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, CategoryLookupSpi.CategorySummary> categoryMap = categoryIds.isEmpty() ? Collections.emptyMap()
                : categoryQueryApi.getCategorySummaries(categoryIds);

        // 3. Batch lấy số lượng tồn kho theo View
        Map<String, BigDecimal> merchantOnHandMap = Collections.emptyMap();
        Map<String, InventoryBalance> storeBalanceMap = Collections.emptyMap();
        String currentStoreName = null;

        if (isStoreView) {
            List<InventoryBalance> balances = inventoryBalanceRepository
                    .findByMerchantIdAndStoreIdAndMerchantProductIdIn(merchantId, storeId, productIds);
            storeBalanceMap = balances.stream()
                    .collect(
                            Collectors.toMap(InventoryBalance::getMerchantProductId, Function.identity(), (a, b) -> a));

            currentStoreName = merchantQueryApi.findStoreById(storeId)
                    .map(StoreQueryDto::storeName)
                    .orElse(storeId);
        } else {
            List<Object[]> rows = inventoryBalanceRepository.sumOnHandQtyByMerchantAndProductIds(merchantId,
                    productIds);
            merchantOnHandMap = new HashMap<>();
            for (Object[] r : rows) {
                if (r[0] != null && r[1] != null) {
                    merchantOnHandMap.put((String) r[0], (BigDecimal) r[1]);
                }
            }
        }

        // 4. Hydrat hóa dữ liệu từng dòng
        final String resolvedStoreName = currentStoreName;
        final Map<String, BigDecimal> finalMerchantOnHandMap = merchantOnHandMap;
        final Map<String, InventoryBalance> finalStoreBalanceMap = storeBalanceMap;

        return productPage.map(prod -> {
            CategoryLookupSpi.CategorySummary cat = prod.categoryId() != null ? categoryMap.get(prod.categoryId())
                    : null;
            String catName = cat != null ? cat.name() : "-";
            String resolvedScope = prod.storeId() != null ? "STORE_SPECIFIC" : "MERCHANT_WIDE";

            // A3 & A5: Phân định UNTRACKED
            if (!prod.trackInventory()) {
                return new InventoryRowDto(
                        prod.productId(),
                        prod.name(),
                        prod.sku(),
                        null,
                        prod.unitCode(),
                        prod.categoryId(),
                        catName,
                        resolvedScope,
                        isStoreView ? storeId : prod.storeId(),
                        isStoreView ? resolvedStoreName : null,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        "UNTRACKED",
                        InventoryStockStatus.UNTRACKED,
                        null,
                        null);
            }

            // A3 & A5: Phân định Store View vs Merchant View
            if (isStoreView) {
                // Sản phẩm thuộc riêng một Store khác
                if (prod.storeId() != null && !prod.storeId().equals(storeId)) {
                    return new InventoryRowDto(
                            prod.productId(),
                            prod.name(),
                            prod.sku(),
                            null,
                            prod.unitCode(),
                            prod.categoryId(),
                            catName,
                            "STORE_SPECIFIC",
                            storeId,
                            resolvedStoreName,
                            BigDecimal.ZERO,
                            BigDecimal.ZERO,
                            BigDecimal.ZERO,
                            "OUT_OF_SCOPE",
                            InventoryStockStatus.OUT_OF_STORE_SCOPE,
                            null,
                            null);
                }

                InventoryBalance bal = finalStoreBalanceMap.get(prod.productId());
                // Sản phẩm TRACKED nhưng chưa có bản ghi Balance tại Store
                if (bal == null) {
                    return new InventoryRowDto(
                            prod.productId(),
                            prod.name(),
                            prod.sku(),
                            null,
                            prod.unitCode(),
                            prod.categoryId(),
                            catName,
                            resolvedScope,
                            storeId,
                            resolvedStoreName,
                            null,
                            BigDecimal.ZERO,
                            BigDecimal.ZERO,
                            "TRACKED",
                            InventoryStockStatus.TRACKED_NO_BALANCE,
                            null,
                            null);
                }

                BigDecimal onHand = bal.getOnHandQty() != null ? bal.getOnHandQty() : BigDecimal.ZERO;
                BigDecimal reserved = BigDecimal.ZERO;
                BigDecimal available = onHand.subtract(reserved);

                InventoryStockStatus stockStatus = determineStockStatus(available);
                BigDecimal unitCost = (hasCostPermission && bal.getAverageUnitCost() != null) ? bal.getAverageUnitCost()
                        : null;

                return new InventoryRowDto(
                        prod.productId(),
                        prod.name(),
                        prod.sku(),
                        null,
                        prod.unitCode(),
                        prod.categoryId(),
                        catName,
                        resolvedScope,
                        storeId,
                        resolvedStoreName,
                        onHand,
                        reserved,
                        available,
                        "TRACKED",
                        stockStatus,
                        null,
                        unitCost);
            } else {
                // MERCHANT_SUMMARY View
                BigDecimal onHand = finalMerchantOnHandMap.get(prod.productId());
                if (onHand == null) {
                    return new InventoryRowDto(
                            prod.productId(),
                            prod.name(),
                            prod.sku(),
                            null,
                            prod.unitCode(),
                            prod.categoryId(),
                            catName,
                            resolvedScope,
                            prod.storeId(),
                            null,
                            null,
                            BigDecimal.ZERO,
                            BigDecimal.ZERO,
                            "TRACKED",
                            InventoryStockStatus.TRACKED_NO_BALANCE,
                            null,
                            null);
                }

                BigDecimal reserved = BigDecimal.ZERO;
                BigDecimal available = onHand.subtract(reserved);
                InventoryStockStatus stockStatus = determineStockStatus(available);

                return new InventoryRowDto(
                        prod.productId(),
                        prod.name(),
                        prod.sku(),
                        null,
                        prod.unitCode(),
                        prod.categoryId(),
                        catName,
                        resolvedScope,
                        prod.storeId(),
                        null,
                        onHand,
                        reserved,
                        available,
                        "TRACKED",
                        stockStatus,
                        null,
                        null // Không cộng gộp chi phí bình quân giữa các store
                );
            }
        });
    }

    // =========================================================================
    // 2. MULTI-STORE INVENTORY MATRIX API (Tối đa 10 cửa hàng)
    // =========================================================================

    @Transactional(readOnly = true)
    public Page<InventoryMatrixRowDto> getInventoryMatrix(
            List<String> storeIds,
            String categoryId,
            String keyword,
            Pageable pageable) {

        if (storeIds == null || storeIds.isEmpty()) {
            throw new BusinessException("Danh sách storeIds không được để trống", HttpStatus.BAD_REQUEST);
        }
        if (storeIds.size() > 10) {
            throw new BusinessException("Ma trận tồn kho chỉ hỗ trợ so sánh tối đa 10 cửa hàng trong một truy vấn",
                    HttpStatus.BAD_REQUEST);
        }

        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();

        // Xác thực quyền truy cập từng cửa hàng
        for (String sid : storeIds) {
            validateStoreAccess(merchantId, membershipId, sid);
        }

        // Batch lấy thông tin Stores
        Map<String, StoreQueryDto> storeMap = merchantQueryApi.findStoresByIds(storeIds);

        // 1. Tra cứu danh sách sản phẩm
        Page<ProductSummaryDto> productPage = merchantProductQueryApi.searchProductsForPricing(
                merchantId, null, null, categoryId, "ACTIVE", keyword, pageable);

        if (productPage.isEmpty()) {
            return Page.empty(pageable);
        }

        List<ProductSummaryDto> products = productPage.getContent();
        Set<String> productIds = products.stream().map(ProductSummaryDto::productId).collect(Collectors.toSet());

        // 2. Batch thông tin Danh mục
        Set<String> categoryIds = products.stream()
                .map(ProductSummaryDto::categoryId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, CategoryLookupSpi.CategorySummary> categoryMap = categoryIds.isEmpty() ? Collections.emptyMap()
                : categoryQueryApi.getCategorySummaries(categoryIds);

        // 3. Batch toàn bộ InventoryBalances của các Stores được chọn
        List<InventoryBalance> balances = inventoryBalanceRepository
                .findByMerchantIdAndStoreIdInAndMerchantProductIdIn(merchantId, storeIds, productIds);

        // Group theo storeId -> (productId -> InventoryBalance)
        Map<String, Map<String, InventoryBalance>> storeProductBalanceMap = new HashMap<>();
        for (InventoryBalance b : balances) {
            storeProductBalanceMap.computeIfAbsent(b.getStoreId(), k -> new HashMap<>())
                    .put(b.getMerchantProductId(), b);
        }

        // Lấy tổng tồn toàn Merchant nếu người dùng có quyền quản trị chuỗi
        var overview = authorizationApi == null ? null
                : authorizationApi.authorize(
                        CatalogPermissions.INVENTORY_OVERVIEW, "MERCHANT", merchantId, merchantId, null);
        boolean canViewMerchantWide = overview != null && overview.allowed()
                && merchantId.equals(overview.merchantId()) && membershipId != null
                && membershipId.equals(overview.membershipId())
                && ("MERCHANT_OWNER".equals(overview.membershipType())
                        || "GROUP_OWNER".equals(overview.membershipType()));
        Map<String, BigDecimal> merchantWideOnHandMap = Collections.emptyMap();
        if (canViewMerchantWide) {
            List<Object[]> rows = inventoryBalanceRepository.sumOnHandQtyByMerchantAndProductIds(merchantId,
                    productIds);
            merchantWideOnHandMap = new HashMap<>();
            for (Object[] r : rows) {
                if (r[0] != null && r[1] != null) {
                    merchantWideOnHandMap.put((String) r[0], (BigDecimal) r[1]);
                }
            }
        }

        final Map<String, BigDecimal> finalMerchantWideMap = merchantWideOnHandMap;

        // 4. Lắp ráp ma trận
        return productPage.map(prod -> {
            CategoryLookupSpi.CategorySummary cat = prod.categoryId() != null ? categoryMap.get(prod.categoryId())
                    : null;
            String catName = cat != null ? cat.name() : "-";

            Map<String, StoreStockSummaryDto> cellMap = new LinkedHashMap<>();
            BigDecimal totalSelectedOnHand = BigDecimal.ZERO;

            for (String sid : storeIds) {
                StoreQueryDto storeDto = storeMap.get(sid);
                String storeName = storeDto != null ? storeDto.storeName() : sid;

                // Nếu sản phẩm thuộc riêng một Store khác
                if (prod.storeId() != null && !prod.storeId().equals(sid)) {
                    cellMap.put(sid, new StoreStockSummaryDto(
                            sid,
                            storeName,
                            BigDecimal.ZERO,
                            BigDecimal.ZERO,
                            BigDecimal.ZERO,
                            InventoryStockStatus.OUT_OF_STORE_SCOPE,
                            "OUT_OF_SCOPE"));
                    continue;
                }

                // Nếu sản phẩm UNTRACKED
                if (!prod.trackInventory()) {
                    cellMap.put(sid, new StoreStockSummaryDto(
                            sid,
                            storeName,
                            BigDecimal.ZERO,
                            BigDecimal.ZERO,
                            BigDecimal.ZERO,
                            InventoryStockStatus.UNTRACKED,
                            "UNTRACKED"));
                    continue;
                }

                Map<String, InventoryBalance> pMap = storeProductBalanceMap.getOrDefault(sid, Collections.emptyMap());
                InventoryBalance b = pMap.get(prod.productId());

                // Nếu chưa có Balance
                if (b == null) {
                    cellMap.put(sid, new StoreStockSummaryDto(
                            sid,
                            storeName,
                            null,
                            BigDecimal.ZERO,
                            null,
                            InventoryStockStatus.TRACKED_NO_BALANCE,
                            "TRACKED"));
                    continue;
                }

                BigDecimal onHand = b.getOnHandQty() != null ? b.getOnHandQty() : BigDecimal.ZERO;
                BigDecimal reserved = BigDecimal.ZERO;
                BigDecimal available = onHand.subtract(reserved);
                InventoryStockStatus status = determineStockStatus(available);

                cellMap.put(sid, new StoreStockSummaryDto(
                        sid,
                        storeName,
                        onHand,
                        reserved,
                        available,
                        status,
                        "TRACKED"));

                totalSelectedOnHand = totalSelectedOnHand.add(onHand);
            }

            BigDecimal totalSelectedAvailable = totalSelectedOnHand;
            BigDecimal totalMerchantOnHand = canViewMerchantWide ? finalMerchantWideMap.get(prod.productId()) : null;

            return new InventoryMatrixRowDto(
                    prod.productId(),
                    prod.name(),
                    prod.sku(),
                    prod.unitCode(),
                    prod.categoryId(),
                    catName,
                    totalSelectedOnHand,
                    totalSelectedAvailable,
                    totalMerchantOnHand,
                    cellMap);
        });
    }

    // =========================================================================
    // 3. LOW STOCK ALERT API (Chuẩn hóa phân trang Database)
    // =========================================================================

    @Transactional(readOnly = true)
    public Page<InventoryRowDto> getLowStockAlerts(String storeId, BigDecimal threshold, Pageable pageable) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();
        BigDecimal actualThreshold = (threshold != null && threshold.compareTo(BigDecimal.ZERO) > 0)
                ? threshold
                : new BigDecimal("10.0000");

        boolean hasCostPermission = canViewCost(merchantId, storeId);

        Page<InventoryBalance> balancePage;
        if (storeId != null && !storeId.isBlank()) {
            validateStoreAccess(merchantId, membershipId, storeId);
            balancePage = inventoryBalanceRepository.findByMerchantIdAndStoreIdAndOnHandQtyLessThanEqual(
                    merchantId, storeId, actualThreshold, pageable);
        } else {
            balancePage = inventoryBalanceRepository.findByMerchantIdAndOnHandQtyLessThanEqual(
                    merchantId, actualThreshold, pageable);
        }

        if (balancePage.isEmpty()) {
            return Page.empty(pageable);
        }

        List<InventoryBalance> balances = balancePage.getContent();
        Set<String> productIds = balances.stream().map(InventoryBalance::getMerchantProductId)
                .collect(Collectors.toSet());
        Set<String> storeIds = balances.stream().map(InventoryBalance::getStoreId).collect(Collectors.toSet());

        Map<String, ProductSummaryDto> productMap = merchantProductQueryApi.getProductSummariesByIds(productIds);
        Map<String, StoreQueryDto> storeMap = storeIds.isEmpty() ? Collections.emptyMap()
                : merchantQueryApi.findStoresByIds(storeIds);

        Set<String> categoryIds = productMap.values().stream()
                .map(ProductSummaryDto::categoryId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, CategoryLookupSpi.CategorySummary> categoryMap = categoryIds.isEmpty() ? Collections.emptyMap()
                : categoryQueryApi.getCategorySummaries(categoryIds);

        return balancePage.map(bal -> {
            ProductSummaryDto prod = productMap.get(bal.getMerchantProductId());
            String prodName = prod != null ? prod.name() : bal.getMerchantProductId();
            String sku = prod != null ? prod.sku() : "-";
            String unitCode = prod != null ? prod.unitCode() : "-";
            String catId = prod != null ? prod.categoryId() : null;
            String catName = (catId != null && categoryMap.containsKey(catId)) ? categoryMap.get(catId).name() : "-";
            String storeName = storeMap.containsKey(bal.getStoreId()) ? storeMap.get(bal.getStoreId()).storeName()
                    : bal.getStoreId();

            BigDecimal onHand = bal.getOnHandQty();
            BigDecimal reserved = BigDecimal.ZERO;
            BigDecimal available = onHand.subtract(reserved);

            InventoryStockStatus stockStatus;
            if (available.compareTo(BigDecimal.ZERO) < 0) {
                stockStatus = InventoryStockStatus.NEGATIVE_STOCK;
            } else if (available.compareTo(BigDecimal.ZERO) == 0) {
                stockStatus = InventoryStockStatus.OUT_OF_STOCK;
            } else {
                stockStatus = InventoryStockStatus.LOW_STOCK;
            }

            BigDecimal unitCost = (hasCostPermission && bal.getAverageUnitCost() != null) ? bal.getAverageUnitCost()
                    : null;

            return new InventoryRowDto(
                    bal.getMerchantProductId(),
                    prodName,
                    sku,
                    null,
                    unitCode,
                    catId,
                    catName,
                    prod != null && prod.storeId() != null ? "STORE_SPECIFIC" : "MERCHANT_WIDE",
                    bal.getStoreId(),
                    storeName,
                    onHand,
                    reserved,
                    available,
                    "TRACKED",
                    stockStatus,
                    actualThreshold,
                    unitCost);
        });
    }

    // =========================================================================
    // PRIVATE HELPERS
    // =========================================================================

    private boolean canViewCost(String merchantId, String storeId) {
        if (authorizationApi != null && merchantId != null) {
            try {
                boolean storeScoped = storeId != null && !storeId.isBlank();
                var decision = authorizationApi.authorize(CatalogPermissions.INVENTORY_COST_VIEW,
                        storeScoped ? "STORE" : "MERCHANT", storeScoped ? storeId : merchantId, merchantId,
                        storeScoped ? storeId : null);
                return decision != null && decision.allowed() && merchantId.equals(decision.merchantId());
            } catch (Exception e) {
                log.debug("Lỗi kiểm tra quyền INVENTORY_COST_VIEW: {}", e.getMessage());
            }
        }
        return false;
    }

    private InventoryStockStatus determineStockStatus(BigDecimal available) {
        if (available.compareTo(BigDecimal.ZERO) < 0) {
            return InventoryStockStatus.NEGATIVE_STOCK;
        }
        if (available.compareTo(BigDecimal.ZERO) == 0) {
            return InventoryStockStatus.OUT_OF_STOCK;
        }
        return InventoryStockStatus.IN_STOCK;
    }

    private void validateStoreAccess(String merchantId, String membershipId, String storeId) {
        if (!merchantQueryApi.isStoreActive(merchantId, storeId)) {
            throw new BusinessException("Cửa hàng không tồn tại hoặc đã ngừng hoạt động: " + storeId,
                    HttpStatus.BAD_REQUEST);
        }
        if (!merchantQueryApi.isStoreAssignedAndActive(membershipId, storeId)) {
            throw new BusinessException("Bạn không có quyền truy cập cửa hàng này: " + storeId, HttpStatus.FORBIDDEN);
        }
    }
}
