package com.posadvance.platform.inventory.internal.inventory.repository;

import com.posadvance.platform.inventory.internal.inventory.entity.InventoryBalance;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface InventoryBalanceRepository extends JpaRepository<InventoryBalance, String>, ReservedStockWriter {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM InventoryBalance b WHERE b.storeId = :storeId AND b.merchantProductId = :productId")
    Optional<InventoryBalance> findForSaleUpdate(@Param("storeId") String storeId, @Param("productId") String productId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE catalog_schema.inventory_balances SET "
            + "average_unit_cost = round((on_hand_qty * average_unit_cost + :quantity * :cost) / (on_hand_qty + :quantity), 4), "
            + "on_hand_qty = on_hand_qty + :quantity, version = version + 1, updated_at = CURRENT_TIMESTAMP "
            + "WHERE balance_id = :balanceId AND merchant_id = :merchantId AND store_id = :storeId "
            + "AND on_hand_qty >= 0 AND average_unit_cost >= 0 AND :quantity > 0 AND :cost >= 0", nativeQuery = true)
    int atomicReturnAtCost(@Param("balanceId") String balanceId, @Param("merchantId") String merchantId,
            @Param("storeId") String storeId, @Param("quantity") BigDecimal quantity, @Param("cost") BigDecimal cost);

    @Query(value = """
            SELECT on_hand_qty FROM catalog_schema.inventory_balances
            WHERE merchant_id = :merchantId AND store_id = :storeId AND merchant_product_id = :productId
            FOR UPDATE
            """, nativeQuery = true)
    Optional<BigDecimal> lockOnHandQuantity(@Param("merchantId") String merchantId,
            @Param("storeId") String storeId, @Param("productId") String productId);

    Optional<InventoryBalance> findByStoreIdAndMerchantProductId(String storeId, String merchantProductId);

    Optional<InventoryBalance> findByMerchantIdAndStoreIdAndMerchantProductId(String merchantId, String storeId, String merchantProductId);

    Page<InventoryBalance> findByMerchantIdAndStoreId(String merchantId, String storeId, Pageable pageable);

    Page<InventoryBalance> findByMerchantId(String merchantId, Pageable pageable);

    Page<InventoryBalance> findByMerchantIdAndStoreIdAndOnHandQtyLessThanEqual(
            String merchantId, String storeId, BigDecimal threshold, Pageable pageable);

    Page<InventoryBalance> findByMerchantIdAndOnHandQtyLessThanEqual(
            String merchantId, BigDecimal threshold, Pageable pageable);

    boolean existsByMerchantIdAndMerchantProductIdAndOnHandQtyGreaterThan(String merchantId, String merchantProductId, BigDecimal qty);

    List<InventoryBalance> findByMerchantIdAndStoreIdAndMerchantProductIdIn(
            String merchantId, String storeId, Collection<String> merchantProductIds);

    List<InventoryBalance> findByMerchantIdAndStoreIdInAndMerchantProductIdIn(
            String merchantId, Collection<String> storeIds, Collection<String> merchantProductIds);

    @Query("SELECT b.merchantProductId, SUM(b.onHandQty) FROM InventoryBalance b WHERE b.merchantId = :merchantId AND b.merchantProductId IN :merchantProductIds GROUP BY b.merchantProductId")
    List<Object[]> sumOnHandQtyByMerchantAndProductIds(
            @Param("merchantId") String merchantId,
            @Param("merchantProductIds") Collection<String> merchantProductIds);

    // atomicDeductStock is implemented by ReservedStockWriter, including HELD when enabled.

    @Modifying(clearAutomatically = true)
    @Query("UPDATE InventoryBalance b SET b.onHandQty = b.onHandQty + :quantity WHERE b.id = :balanceId")
    int atomicAddStock(@Param("balanceId") String balanceId, @Param("quantity") BigDecimal quantity);
}
