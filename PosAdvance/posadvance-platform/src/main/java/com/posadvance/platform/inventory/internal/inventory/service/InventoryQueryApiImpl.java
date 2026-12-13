package com.posadvance.platform.inventory.internal.inventory.service;

import com.posadvance.platform.inventory.api.InventoryQueryApi;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryBalance;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryBalanceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryQueryApiImpl implements InventoryQueryApi {

    private final InventoryBalanceRepository balanceRepository;

    @Override
    @Transactional(readOnly = true)
    public Map<String, BigDecimal> getStockQuantitiesForStore(
            String merchantId, String storeId, Collection<String> productIds) {
        if (merchantId == null || storeId == null || productIds == null || productIds.isEmpty()) {
            return Collections.emptyMap();
        }

        List<InventoryBalance> balances = balanceRepository
                .findByMerchantIdAndStoreIdAndMerchantProductIdIn(merchantId, storeId, productIds);

        return balances.stream().collect(Collectors.toMap(
                InventoryBalance::getMerchantProductId,
                InventoryBalance::getOnHandQty,
                (existing, replacement) -> existing
        ));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, BigDecimal> getTotalStockQuantitiesForMerchant(
            String merchantId, Collection<String> productIds) {
        if (merchantId == null || productIds == null || productIds.isEmpty()) {
            return Collections.emptyMap();
        }

        List<Object[]> rows = balanceRepository.sumOnHandQtyByMerchantAndProductIds(merchantId, productIds);
        Map<String, BigDecimal> result = new HashMap<>();
        for (Object[] row : rows) {
            String pid = (String) row[0];
            BigDecimal total = (BigDecimal) row[1];
            if (pid != null) {
                result.put(pid, total != null ? total : BigDecimal.ZERO);
            }
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Map<String, BigDecimal>> getStockQuantitiesForStores(
            String merchantId, Collection<String> storeIds, Collection<String> productIds) {
        if (merchantId == null || storeIds == null || storeIds.isEmpty() || productIds == null || productIds.isEmpty()) {
            return Collections.emptyMap();
        }

        List<InventoryBalance> balances = balanceRepository
                .findByMerchantIdAndStoreIdInAndMerchantProductIdIn(merchantId, storeIds, productIds);

        Map<String, Map<String, BigDecimal>> result = new HashMap<>();
        for (InventoryBalance b : balances) {
            result.computeIfAbsent(b.getStoreId(), k -> new HashMap<>())
                    .put(b.getMerchantProductId(), b.getOnHandQty());
        }
        return result;
    }
}

