package com.posadvance.platform.inventory.internal.inventory.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.inventory.internal.domain.InventoryAvailability;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryBalance;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryBalanceRepository;
import com.posadvance.platform.inventory.internal.reservation.ReservedQuantityQuery;
import com.posadvance.platform.product.api.spi.ProductInventoryLookupSpi;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tra cứu tồn kho phục vụ Product theo DEC-09/BUG-008.
 *
 * <p>Available = sellable on-hand - matching active reserved. Sellable loại
 * lô không ACTIVE hoặc đã hết hạn khi Product có dữ liệu lô; reserved lấy
 * batch theo Merchant/Store/Product và TTL payment reservation. Drift
 * (reserved vượt sellable, tồn âm) bị báo lỗi, không clamp và không bịa 0.</p>
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductInventoryLookupSpiImpl implements ProductInventoryLookupSpi {

    private final InventoryBalanceRepository inventoryBalanceRepository;
    private final ReservedQuantityQuery reservedQuantityQuery;
    private final EntityManager entityManager;

    // --- Hàm phụ trợ ---

    private boolean isNullOrBlank(String value) {
        return value == null || value.isBlank();
    }

    /** Sellable theo lô ACTIVE chưa hết hạn; khóa storeId -> productId. */
    private Map<String, Map<String, BigDecimal>> sellableLotQuantities(
            String merchantId, Collection<String> storeIds, Collection<String> productIds) {
        List<Object[]> rows = entityManager.createQuery(
                        "select b.storeId, b.merchantProductId, coalesce(sum(b.onHandQty),0) "
                                + "from LotBalance b, StockLot l "
                                + "where b.lotId=l.lotId and b.merchantId=:merchant and l.merchantId=:merchant "
                                + "and b.storeId in :stores and l.storeId=b.storeId "
                                + "and b.merchantProductId in :products and l.merchantProductId=b.merchantProductId "
                                + "and l.status='ACTIVE' and (l.expiryAt is null or l.expiryAt>:now) "
                                + "group by b.storeId, b.merchantProductId", Object[].class)
                .setParameter("merchant", merchantId)
                .setParameter("stores", storeIds)
                .setParameter("products", productIds)
                .setParameter("now", LocalDateTime.now())
                .getResultList();
        Map<String, Map<String, BigDecimal>> result = new HashMap<>();
        for (Object[] row : rows) {
            result.computeIfAbsent((String) row[0], key -> new HashMap<>())
                    .put((String) row[1], (BigDecimal) row[2]);
        }
        return result;
    }

    private StockSummary toStockSummary(InventoryBalance balance,
                                        Map<String, Map<String, BigDecimal>> sellableLots,
                                        Map<String, Map<String, BigDecimal>> reserved) {
        BigDecimal sellable = sellableLots.getOrDefault(balance.getStoreId(), Map.of())
                .getOrDefault(balance.getMerchantProductId(), balance.getOnHandQty());
        BigDecimal activeReserved = reserved.getOrDefault(balance.getStoreId(), Map.of())
                .getOrDefault(balance.getMerchantProductId(), BigDecimal.ZERO);
        try {
            BigDecimal available = InventoryAvailability.available(sellable, activeReserved);
            return new StockSummary(balance.getMerchantProductId(), balance.getStoreId(),
                    sellable, available, activeReserved);
        } catch (IllegalArgumentException | IllegalStateException ex) {
            throw new BusinessException("RESERVATION_CAPACITY_DRIFT", HttpStatus.CONFLICT);
        }
    }

    // --- Nghiệp vụ chính ---

    @Override
    public Map<String, StockSummary> getStoreStockSummaries(
            String merchantId, String storeId, Collection<String> productIds) {
        if (isNullOrBlank(merchantId) || isNullOrBlank(storeId)
                || productIds == null || productIds.isEmpty()) {
            return Map.of();
        }
        List<InventoryBalance> balances = inventoryBalanceRepository
                .findByMerchantIdAndStoreIdAndMerchantProductIdIn(merchantId, storeId, productIds);
        var sellable = sellableLotQuantities(merchantId, List.of(storeId), productIds);
        var reserved = reservedQuantityQuery.activeReserved(merchantId, List.of(storeId), productIds);
        Map<String, StockSummary> result = new HashMap<>();
        for (InventoryBalance balance : balances) {
            result.put(balance.getMerchantProductId(), toStockSummary(balance, sellable, reserved));
        }
        return result;
    }

    @Override
    public Map<String, BigDecimal> getMerchantTotalOnHandQuantities(
            String merchantId, Collection<String> productIds) {
        if (isNullOrBlank(merchantId) || productIds == null || productIds.isEmpty()) {
            return Map.of();
        }
        Map<String, BigDecimal> result = new HashMap<>();
        for (Object[] row : inventoryBalanceRepository
                .sumOnHandQtyByMerchantAndProductIds(merchantId, productIds)) {
            result.put((String) row[0], (BigDecimal) row[1]);
        }
        return result;
    }

    @Override
    public Map<String, Map<String, StockSummary>> getMatrixStockSummaries(
            String merchantId, Collection<String> storeIds, Collection<String> productIds) {
        if (isNullOrBlank(merchantId) || storeIds == null || storeIds.isEmpty()
                || productIds == null || productIds.isEmpty()) {
            return Map.of();
        }
        List<InventoryBalance> balances = inventoryBalanceRepository
                .findByMerchantIdAndStoreIdInAndMerchantProductIdIn(merchantId, storeIds, productIds);
        var sellable = sellableLotQuantities(merchantId, storeIds, productIds);
        var reserved = reservedQuantityQuery.activeReserved(merchantId, storeIds, productIds);
        Map<String, Map<String, StockSummary>> result = new HashMap<>();
        for (InventoryBalance balance : balances) {
            result.computeIfAbsent(balance.getStoreId(), key -> new HashMap<>())
                    .put(balance.getMerchantProductId(), toStockSummary(balance, sellable, reserved));
        }
        return result;
    }
}
