package com.posadvance.platform.price.internal.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.price.api.PricingQueryApi;
import com.posadvance.platform.price.internal.entity.MerchantProductBasePrice;
import com.posadvance.platform.price.internal.entity.ScheduledProductPricing;
import com.posadvance.platform.price.internal.entity.StoreProductBasePrice;
import com.posadvance.platform.price.internal.repository.MerchantProductBasePriceRepository;
import com.posadvance.platform.price.internal.repository.ScheduledProductPricingRepository;
import com.posadvance.platform.price.internal.repository.StoreProductBasePriceRepository;

import lombok.RequiredArgsConstructor;

/**
 * Cài đặt {@link PricingQueryApi} (Đợt 4 Commit 2a): một nguồn giá
 * duy nhất theo {@code (merchantId, productId, unitCode)}, bốn tầng
 * tenant STORE_SCHEDULED &gt; STORE_BASE &gt; MERCHANT_SCHEDULED &gt;
 * MERCHANT_BASE &gt; PRICE_NOT_CONFIGURED (ADR-PRICING-004, không
 * fallback System base, không suy giá đơn vị lớn từ đơn vị nhỏ).
 *
 * <p>Zero N+1: mỗi tầng tối đa một query lô cho cả lượt gọi, bất kể
 * số khóa/số Điểm; guard rỗng trả Map rỗng không bắn {@code IN ()}.
 * Chỉ query ba bảng giá của module Price; không JOIN Promotion,
 * không query schema Product (caller cấp khóa đã xác minh). Bean này
 * không phụ thuộc Product nên Product/POS/UOM phụ thuộc
 * PricingQueryApi không tạo vòng bean product &lt;-&gt; price
 * (PricingUnitResolver của đường ghi vẫn đi qua ProductCatalogQueryApi
 * như Commit 1).</p>
 *
 * <p>Dòng legacy {@code product_id IS NULL} (chưa ánh xạ được ở
 * V5_145) vẫn tra được qua {@code merchant_product_id} khi unit_code
 * khớp; khi cả dòng canonical lẫn legacy cùng khóa thì dòng
 * canonical thắng, không nhân đôi. Hai dòng cùng tầng/cùng khóa sau
 * khi ưu tiên canonical là dữ liệu bẩn: fail-closed
 * {@code AMBIGUOUS_PRICE} 409, không chọn bừa. Dòng giá null (lịch
 * mode ngoài MANUAL chưa có giá) hoặc giá âm (dữ liệu bẩn) không
 * thắng tầng, rơi xuống tầng dưới/PRICE_NOT_CONFIGURED.</p>
 */
@Service
@RequiredArgsConstructor
public class PricingQueryApiImpl implements PricingQueryApi {

    /** Múi giờ dữ liệu lịch giá cũ (quyết định Owner Đợt 4). */
    static final ZoneId PRICING_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final MerchantProductBasePriceRepository merchantBasePriceRepository;
    private final StoreProductBasePriceRepository storeBasePriceRepository;
    private final ScheduledProductPricingRepository scheduledPricingRepository;

    @Override
    @Transactional(readOnly = true)
    public Map<ProductUnitKey, EffectivePriceView> resolveEffectivePrices(
            String merchantId, String storeId,
            Collection<ProductUnitKey> keys, Instant atTime) {
        List<ProductUnitKey> normalized = normalizeKeys(keys);
        if (isBlank(merchantId) || normalized.isEmpty()) {
            return Map.of();
        }
        String store = isBlank(storeId) ? null : storeId.trim();
        Map<StoreProductUnitKey, EffectivePriceView> resolved =
                resolve(merchantId.trim(), listWithNullStore(store), normalized, atTime);
        Map<ProductUnitKey, EffectivePriceView> result = new LinkedHashMap<>();
        for (ProductUnitKey key : normalized) {
            result.put(key, resolved.get(
                    new StoreProductUnitKey(store, key.productId(), key.unitCode())));
        }
        return Map.copyOf(result);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, List<EffectivePriceView>> resolveStoreProductPriceMatrix(
            String merchantId, String storeId,
            Collection<String> productIds, Instant atTime) {
        List<String> products = normalizeIds(productIds);
        if (isBlank(merchantId) || products.isEmpty()) {
            return Map.of();
        }
        String store = isBlank(storeId) ? null : storeId.trim();
        Instant at = atTime != null ? atTime : Instant.now();
        TierRows rows = loadTierRows(merchantId.trim(),
                store == null ? List.of() : List.of(store), products, null, at);
        // Hợp unit_code đã cấu hình ở mọi tầng; sản phẩm chưa có dòng
        // giá nào vẫn có mặt với danh sách rỗng tường minh.
        Set<ProductUnitKey> keys = new LinkedHashSet<>();
        rows.storeScheduled().forEach(r -> addKey(keys, products, r.getProductId(),
                r.getMerchantProductId(), r.getUnitCode()));
        rows.storeBase().forEach(r -> addKey(keys, products, r.getProductId(),
                r.getMerchantProductId(), r.getUnitCode()));
        rows.merchantScheduled().forEach(r -> addKey(keys, products, r.getProductId(),
                r.getMerchantProductId(), r.getUnitCode()));
        rows.merchantBase().forEach(r -> addKey(keys, products, r.getProductId(),
                r.getMerchantProductId(), r.getUnitCode()));
        Map<StoreProductUnitKey, EffectivePriceView> resolved = buildViews(
                listWithNullStore(store), List.copyOf(keys), rows);
        Map<String, List<EffectivePriceView>> result = new LinkedHashMap<>();
        for (String productId : products) {
            List<EffectivePriceView> views = keys.stream()
                    .filter(k -> k.productId().equals(productId))
                    .map(k -> resolved.get(
                            new StoreProductUnitKey(store, k.productId(), k.unitCode())))
                    .sorted(Comparator.comparing(EffectivePriceView::unitCode))
                    .toList();
            result.put(productId, views);
        }
        return Map.copyOf(result);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<StoreProductUnitKey, EffectivePriceView> resolveEffectivePricesForStores(
            String merchantId, Collection<String> storeIds,
            Collection<ProductUnitKey> keys, Instant atTime) {
        List<ProductUnitKey> normalized = normalizeKeys(keys);
        List<String> stores = normalizeIds(storeIds);
        if (isBlank(merchantId) || stores.isEmpty() || normalized.isEmpty()) {
            return Map.of();
        }
        // Luôn kèm tầng Chuỗi storeId=null bên cạnh từng Điểm yêu cầu.
        List<String> storesWithMerchantTier = new ArrayList<>();
        storesWithMerchantTier.add(null);
        storesWithMerchantTier.addAll(stores);
        return resolve(merchantId.trim(), storesWithMerchantTier, normalized, atTime);
    }

    // --- Lõi giải giá: nạp 4 tầng (mỗi tầng 1 query) rồi chọn thắng ---

    private Map<StoreProductUnitKey, EffectivePriceView> resolve(
            String merchantId, List<String> stores,
            List<ProductUnitKey> keys, Instant atTime) {
        Instant at = atTime != null ? atTime : Instant.now();
        List<String> productIds = keys.stream().map(ProductUnitKey::productId)
                .distinct().toList();
        List<String> unitCodes = keys.stream().map(ProductUnitKey::unitCode)
                .distinct().toList();
        List<String> realStores = stores.stream().filter(s -> s != null).toList();
        TierRows rows = loadTierRows(merchantId, realStores, productIds, unitCodes, at);
        return buildViews(stores, keys, rows);
    }

    /**
     * Nạp bốn tầng, mỗi tầng tối đa một query. {@code unitCodes} null
     * nghĩa là mọi đơn vị đã cấu hình (ma trận); danh sách rỗng
     * không bao giờ được truyền xuống query.
     */
    private TierRows loadTierRows(String merchantId, List<String> realStores,
                                  List<String> productIds, List<String> unitCodes,
                                  Instant at) {
        LocalDateTime atLocal = LocalDateTime.ofInstant(at, PRICING_ZONE);
        List<ScheduledProductPricing> storeScheduled = List.of();
        List<StoreProductBasePrice> storeBase = List.of();
        if (!realStores.isEmpty()) {
            storeScheduled = unitCodes == null
                    ? scheduledPricingRepository.findActiveStoreScheduledAllUnits(
                            merchantId, realStores, productIds, at, atLocal)
                    : scheduledPricingRepository.findActiveStoreScheduled(
                            merchantId, realStores, productIds, unitCodes, at, atLocal);
            storeBase = unitCodes == null
                    ? storeBasePriceRepository.findActiveByStoreIdsAndProductIds(
                            merchantId, realStores, productIds)
                    : storeBasePriceRepository.findActiveByStoreIdsAndProductIdsAndUnitCodes(
                            merchantId, realStores, productIds, unitCodes);
        }
        List<ScheduledProductPricing> merchantScheduled = unitCodes == null
                ? scheduledPricingRepository.findActiveMerchantScheduledAllUnits(
                        merchantId, productIds, at, atLocal)
                : scheduledPricingRepository.findActiveMerchantScheduled(
                        merchantId, productIds, unitCodes, at, atLocal);
        List<MerchantProductBasePrice> merchantBase = unitCodes == null
                ? merchantBasePriceRepository.findActiveByProductIds(merchantId, productIds)
                : merchantBasePriceRepository.findActiveByProductIdsAndUnitCodes(
                        merchantId, productIds, unitCodes);
        return new TierRows(storeScheduled, storeBase, merchantScheduled, merchantBase);
    }

    private Map<StoreProductUnitKey, EffectivePriceView> buildViews(
            List<String> stores, List<ProductUnitKey> keys, TierRows rows) {
        Map<StoreProductUnitKey, ScheduledProductPricing> storeScheduled = index(
                rows.storeScheduled(),
                r -> new StoreProductUnitKey(r.getStoreId(),
                        effectiveProductId(r.getProductId(), r.getMerchantProductId()),
                        normalizeUnit(r.getUnitCode())),
                r -> r.getProductId() != null,
                ScheduledProductPricing::getBaseSalePrice);
        Map<StoreProductUnitKey, StoreProductBasePrice> storeBase = index(
                rows.storeBase(),
                r -> new StoreProductUnitKey(r.getStoreId(),
                        effectiveProductId(r.getProductId(), r.getMerchantProductId()),
                        normalizeUnit(r.getUnitCode())),
                r -> r.getProductId() != null,
                StoreProductBasePrice::getBaseSalePrice);
        Map<ProductUnitKey, ScheduledProductPricing> merchantScheduled = index(
                rows.merchantScheduled(),
                r -> new ProductUnitKey(
                        effectiveProductId(r.getProductId(), r.getMerchantProductId()),
                        normalizeUnit(r.getUnitCode())),
                r -> r.getProductId() != null,
                ScheduledProductPricing::getBaseSalePrice);
        Map<ProductUnitKey, MerchantProductBasePrice> merchantBase = index(
                rows.merchantBase(),
                r -> new ProductUnitKey(
                        effectiveProductId(r.getProductId(), r.getMerchantProductId()),
                        normalizeUnit(r.getUnitCode())),
                r -> r.getProductId() != null,
                MerchantProductBasePrice::getBaseSalePrice);

        Map<StoreProductUnitKey, EffectivePriceView> result = new LinkedHashMap<>();
        for (String store : stores) {
            for (ProductUnitKey key : keys) {
                result.put(new StoreProductUnitKey(store, key.productId(), key.unitCode()),
                        pickWinner(store, key, storeScheduled, storeBase,
                                merchantScheduled, merchantBase));
            }
        }
        return Map.copyOf(result);
    }

    private EffectivePriceView pickWinner(
            String store, ProductUnitKey key,
            Map<StoreProductUnitKey, ScheduledProductPricing> storeScheduled,
            Map<StoreProductUnitKey, StoreProductBasePrice> storeBase,
            Map<ProductUnitKey, ScheduledProductPricing> merchantScheduled,
            Map<ProductUnitKey, MerchantProductBasePrice> merchantBase) {
        if (store != null) {
            ScheduledProductPricing scheduled = storeScheduled.get(
                    new StoreProductUnitKey(store, key.productId(), key.unitCode()));
            if (scheduled != null) {
                return scheduledView(store, key, scheduled, AppliedTier.STORE_SCHEDULED);
            }
            StoreProductBasePrice base = storeBase.get(
                    new StoreProductUnitKey(store, key.productId(), key.unitCode()));
            if (base != null) {
                return new EffectivePriceView(store, key.productId(), key.unitCode(),
                        true, null, base.getBaseSalePrice(), base.getCurrencyCode(),
                        "MANUAL", AppliedTier.STORE_BASE, base.getId(),
                        null, null, base.getVersion());
            }
        }
        ScheduledProductPricing scheduled = merchantScheduled.get(key);
        if (scheduled != null) {
            return scheduledView(store, key, scheduled, AppliedTier.MERCHANT_SCHEDULED);
        }
        MerchantProductBasePrice base = merchantBase.get(key);
        if (base != null) {
            return new EffectivePriceView(store, key.productId(), key.unitCode(),
                    true, null, base.getBaseSalePrice(), base.getCurrencyCode(),
                    base.getPricingMode() != null ? base.getPricingMode().name() : "MANUAL",
                    AppliedTier.MERCHANT_BASE, base.getId(), null, null, base.getVersion());
        }
        return EffectivePriceView.notConfigured(store, key.productId(), key.unitCode());
    }

    private EffectivePriceView scheduledView(String store, ProductUnitKey key,
                                             ScheduledProductPricing row,
                                             AppliedTier tier) {
        return new EffectivePriceView(store, key.productId(), key.unitCode(),
                true, null, row.getBaseSalePrice(), "VND",
                row.getPricingMode() != null ? row.getPricingMode().name() : "MANUAL",
                tier, row.getId(), row.getStartsAt(), row.getEndsAt(), row.getVersion());
    }

    /**
     * Lập chỉ mục một tầng theo khóa: bỏ dòng giá null/âm và dòng
     * thiếu unit_code; dòng canonical (product_id có giá trị) thắng
     * dòng legacy cùng khóa; còn trùng sau ưu tiên thì AMBIGUOUS_PRICE.
     */
    private static <K, T> Map<K, T> index(List<T> rows, Function<T, K> keyOf,
                                          Function<T, Boolean> canonical,
                                          Function<T, BigDecimal> priceOf) {
        Map<K, List<T>> grouped = new LinkedHashMap<>();
        for (T row : rows == null ? List.<T>of() : rows) {
            BigDecimal price = priceOf.apply(row);
            if (price == null || price.signum() < 0) {
                continue;
            }
            K key = keyOf.apply(row);
            if (key instanceof ProductUnitKey puk && !puk.isValid()) {
                continue;
            }
            if (key instanceof StoreProductUnitKey spuk
                    && !spuk.productUnitKey().isValid()) {
                continue;
            }
            grouped.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
        }
        Map<K, T> result = new LinkedHashMap<>();
        grouped.forEach((key, candidates) -> {
            List<T> preferred = candidates.stream()
                    .filter(r -> Boolean.TRUE.equals(canonical.apply(r))).toList();
            List<T> winners = preferred.isEmpty() ? candidates : preferred;
            if (winners.size() > 1) {
                throw new BusinessException("AMBIGUOUS_PRICE", HttpStatus.CONFLICT);
            }
            result.put(key, winners.get(0));
        });
        return result;
    }

    private record TierRows(
            List<ScheduledProductPricing> storeScheduled,
            List<StoreProductBasePrice> storeBase,
            List<ScheduledProductPricing> merchantScheduled,
            List<MerchantProductBasePrice> merchantBase) {
    }

    // --- Chuẩn hóa đầu vào ---

    private static List<ProductUnitKey> normalizeKeys(Collection<ProductUnitKey> keys) {
        if (keys == null || keys.isEmpty()) {
            return List.of();
        }
        return keys.stream()
                .filter(k -> k != null && k.isValid())
                .distinct()
                .toList();
    }

    private static List<String> normalizeIds(Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return ids.stream()
                .filter(id -> id != null && !id.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
    }

    private static List<String> listWithNullStore(String store) {
        List<String> stores = new ArrayList<>();
        stores.add(store);
        return stores;
    }

    private static void addKey(Set<ProductUnitKey> keys, List<String> products,
                               String productId, String merchantProductId,
                               String unitCode) {
        String effective = effectiveProductId(productId, merchantProductId);
        ProductUnitKey key = new ProductUnitKey(effective, normalizeUnit(unitCode));
        if (key.isValid() && products.contains(key.productId())) {
            keys.add(key);
        }
    }

    private static String effectiveProductId(String productId, String merchantProductId) {
        return productId != null && !productId.isBlank() ? productId : merchantProductId;
    }

    private static String normalizeUnit(String unitCode) {
        return unitCode == null || unitCode.isBlank() ? null
                : unitCode.trim().toUpperCase(Locale.ROOT);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
