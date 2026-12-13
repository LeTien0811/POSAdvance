package com.posadvance.platform.inventory.internal.stock.repository;

import com.posadvance.platform.inventory.internal.stock.entity.StockTransfer;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StockTransferRepository extends JpaRepository<StockTransfer, String> {

    Optional<StockTransfer> findByIdAndMerchantId(String id, String merchantId);

    Page<StockTransfer> findByMerchantId(String merchantId, Pageable pageable);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select t from StockTransfer t where t.id = :id and t.merchantId = :merchantId")
    Optional<StockTransfer> findForUpdate(@org.springframework.data.repository.query.Param("id") String id,
            @org.springframework.data.repository.query.Param("merchantId") String merchantId);

    @org.springframework.data.jpa.repository.Query("""
        select t from StockTransfer t
        where t.merchantId = :merchantId
          and (t.fromStoreId in :storeIds or t.toStoreId in :storeIds)
          and (:fromStoreId is null or t.fromStoreId = :fromStoreId)
          and (:toStoreId is null or t.toStoreId = :toStoreId)
          and (:relatedStoreId is null or t.fromStoreId = :relatedStoreId or t.toStoreId = :relatedStoreId)
          and (:status is null or t.status = :status)
        """)
    Page<StockTransfer> findReadableTransfers(
            @org.springframework.data.repository.query.Param("merchantId") String merchantId,
            @org.springframework.data.repository.query.Param("storeIds") java.util.Collection<String> storeIds,
            @org.springframework.data.repository.query.Param("fromStoreId") String fromStoreId,
            @org.springframework.data.repository.query.Param("toStoreId") String toStoreId,
            @org.springframework.data.repository.query.Param("relatedStoreId") String relatedStoreId,
            @org.springframework.data.repository.query.Param("status") com.posadvance.platform.inventory.internal.stock.enums.StockTransferStatus status,
            Pageable pageable);

    Page<StockTransfer> findByMerchantIdAndFromStoreIdOrMerchantIdAndToStoreId(
            String merchantId1, String fromStoreId,
            String merchantId2, String toStoreId,
            Pageable pageable);

    boolean existsByMerchantIdAndTransferNo(String merchantId, String transferNo);
}
