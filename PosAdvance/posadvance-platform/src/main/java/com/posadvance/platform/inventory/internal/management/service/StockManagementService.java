package com.posadvance.platform.inventory.internal.management.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.exception.ResourceNotFoundException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.inventory.internal.management.dto.*;
import com.posadvance.platform.inventory.internal.stock.entity.*;
import com.posadvance.platform.inventory.internal.stock.enums.StockTransferStatus;
import com.posadvance.platform.inventory.internal.stock.repository.*;
import com.posadvance.platform.merchant.api.dto.MembershipQueryDto;
import com.posadvance.platform.merchant.api.dto.StoreQueryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.product.api.MerchantProductQueryApi;
import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Service quản lý chứng từ kho tổng hợp (Unified Stock Document Management).
 * Hỗ trợ tra cứu điều chuyển liên chi nhánh, bảng tổng hợp chứng từ kho (ALL, RECEIPT, ISSUE, TRANSFER)
 * và chi tiết chứng từ kho đã hydrat hóa ngữ cảnh sản phẩm cùng bảo mật phân quyền giá vốn (Zero N+1).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StockManagementService {

    private final StockTransferRepository stockTransferRepository;
    private final StockReceiptRepository stockReceiptRepository;
    private final StockIssueVoucherRepository stockIssueVoucherRepository;
    private final StockTakeAdjustmentRepository stockTakeAdjustmentRepository;
    private final MerchantProductQueryApi merchantProductQueryApi;
    private final MerchantQueryApi merchantQueryApi;
    private final AuthorizationApi authorizationApi;
    private final EntityManager entityManager;
    private final com.posadvance.platform.inventory.internal.stock.service.StockReceiptAccessPolicy receiptAccessPolicy;
    private final com.posadvance.platform.inventory.internal.stock.service.StockTransferService transferAccess;

    // =========================================================================
    // 1. STOCK TRANSFER SEARCH & LISTING
    // =========================================================================

    @Transactional(readOnly = true)
    public Page<UnifiedStockDocumentDto> getTransfers(
            String fromStoreId,
            String toStoreId,
            StockTransferStatus status,
            Pageable pageable) {

        return transferSummaries(transferAccess.getReadableTransfers(fromStoreId, toStoreId, status, pageable), pageable);
    }

    private Page<UnifiedStockDocumentDto> transferSummaries(Page<StockTransfer> page, Pageable pageable) {
        if (page.isEmpty()) {
            return new PageImpl<>(Collections.emptyList(), pageable, page.getTotalElements());
        }

        // 1. Batch Stores
        Set<String> storeIds = new HashSet<>();
        page.getContent().forEach(t -> {
            if (t.getFromStoreId() != null) storeIds.add(t.getFromStoreId());
            if (t.getToStoreId() != null) storeIds.add(t.getToStoreId());
        });
        Map<String, StoreQueryDto> storeMap = storeIds.isEmpty() ? Collections.emptyMap()
                : merchantQueryApi.findStoresByIds(storeIds);

        // 2. Batch Memberships
        Set<String> membershipIds = page.getContent().stream()
                .map(StockTransfer::getCreatedByMembershipId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, MembershipQueryDto> membershipMap = membershipIds.isEmpty() ? Collections.emptyMap()
                : merchantQueryApi.findMembershipsByIds(membershipIds);

        return page.map(t -> {
            String fromName = storeMap.containsKey(t.getFromStoreId()) ? storeMap.get(t.getFromStoreId()).storeName() : t.getFromStoreId();
            String toName = storeMap.containsKey(t.getToStoreId()) ? storeMap.get(t.getToStoreId()).storeName() : t.getToStoreId();
            String creatorName = membershipMap.containsKey(t.getCreatedByMembershipId())
                    ? membershipMap.get(t.getCreatedByMembershipId()).membershipType() : t.getCreatedByMembershipId();

            int totalItems = t.getItems() != null ? t.getItems().size() : 0;
            BigDecimal totalQty = (t.getItems() != null)
                    ? t.getItems().stream().map(StockTransferItem::getQuantity).reduce(BigDecimal.ZERO, BigDecimal::add)
                    : BigDecimal.ZERO;

            return new UnifiedStockDocumentDto(
                    t.getId(),
                    StockDocumentType.TRANSFER,
                    t.getTransferNo(),
                    t.getFromStoreId(),
                    fromName,
                    t.getToStoreId(),
                    toName,
                    t.getStatus().name(),
                    totalItems,
                    totalQty,
                    null,
                    t.getNotes(),
                    t.getCreatedByMembershipId(),
                    creatorName,
                    t.getCreatedAt()
            );
        });
    }

    // =========================================================================
    // 2. UNIFIED STOCK DOCUMENTS LISTING (ALL, RECEIPT, ISSUE, TRANSFER)
    // =========================================================================

    @Transactional(readOnly = true)
    public Page<UnifiedStockDocumentDto> getUnifiedDocuments(
            String storeId,
            StockDocumentType type,
            Pageable pageable) {

        String merchantId = SecurityUtils.getCurrentMerchantId();
        // Scope all single-Store receipt/ALL queries before SQL or metadata hydration.
        // Transfer-only reads use the approved source-or-destination READ policy.
        if (type != StockDocumentType.TRANSFER) {
            merchantId = receiptAccessPolicy.currentActor().merchantId();
            storeId = receiptAccessPolicy.resolveReadStore(merchantId, storeId);
        }
        boolean hasCostPermission = type != StockDocumentType.TRANSFER && canViewCost(merchantId, storeId);

        if (type == StockDocumentType.TRANSFER) {
            return transferSummaries(transferAccess.getReadableTransfersRelatedTo(storeId, pageable), pageable);
        }
        // ALL is scoped in both its COUNT and data query; it must not expose
        // Transfer rows or counts unrelated to Stores the actor may READ.

        if (type == StockDocumentType.RECEIPT) {
            Page<StockReceipt> receiptPage = (storeId != null && !storeId.isBlank())
                    ? stockReceiptRepository.findByMerchantIdAndStoreId(merchantId, storeId, pageable)
                    : stockReceiptRepository.findByMerchantId(merchantId, pageable);

            Set<String> storeIds = receiptPage.getContent().stream().map(StockReceipt::getStoreId).collect(Collectors.toSet());
            Map<String, StoreQueryDto> storeMap = storeIds.isEmpty() ? Collections.emptyMap() : merchantQueryApi.findStoresByIds(storeIds);

            return receiptPage.map(r -> {
                String storeName = storeMap.containsKey(r.getStoreId()) ? storeMap.get(r.getStoreId()).storeName() : r.getStoreId();
                int itemsCount = r.getItems() != null ? r.getItems().size() : 0;
                BigDecimal totalQty = (r.getItems() != null)
                        ? r.getItems().stream().map(StockReceiptItem::getQuantityReceived).reduce(BigDecimal.ZERO, BigDecimal::add)
                        : BigDecimal.ZERO;
                BigDecimal totalAmount = (hasCostPermission && r.getItems() != null)
                        ? r.getItems().stream().map(StockReceiptItem::getLineTotal).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add)
                        : null;

                return new UnifiedStockDocumentDto(
                        r.getId(),
                        StockDocumentType.RECEIPT,
                        r.getReceiptNo(),
                        r.getStoreId(),
                        storeName,
                        null,
                        null,
                        r.getStatus().name(),
                        itemsCount,
                        totalQty,
                        totalAmount,
                        r.getNotes(),
                        r.getCreatedByMembershipId(),
                        r.getCreatedByMembershipId(),
                        r.getCreatedAt()
                );
            });
        }

        if (type == StockDocumentType.ISSUE) {
            Page<StockIssueVoucher> issuePage = (storeId != null && !storeId.isBlank())
                    ? stockIssueVoucherRepository.findByMerchantIdAndStoreId(merchantId, storeId, pageable)
                    : stockIssueVoucherRepository.findByMerchantId(merchantId, pageable);

            Set<String> storeIds = issuePage.getContent().stream().map(StockIssueVoucher::getStoreId).collect(Collectors.toSet());
            Map<String, StoreQueryDto> storeMap = storeIds.isEmpty() ? Collections.emptyMap() : merchantQueryApi.findStoresByIds(storeIds);

            return issuePage.map(i -> {
                String storeName = storeMap.containsKey(i.getStoreId()) ? storeMap.get(i.getStoreId()).storeName() : i.getStoreId();
                int itemsCount = i.getItems() != null ? i.getItems().size() : 0;
                BigDecimal totalQty = (i.getItems() != null)
                        ? i.getItems().stream().map(StockIssueItem::getQuantityIssued).reduce(BigDecimal.ZERO, BigDecimal::add)
                        : BigDecimal.ZERO;

                return new UnifiedStockDocumentDto(
                        i.getId(),
                        StockDocumentType.ISSUE,
                        i.getVoucherNo(),
                        i.getStoreId(),
                        storeName,
                        null,
                        null,
                        i.getStatus().name(),
                        itemsCount,
                        totalQty,
                        null,
                        i.getNotes(),
                        i.getCreatedByMembershipId(),
                        i.getCreatedByMembershipId(),
                        i.getCreatedAt()
                );
            });
        }

        // type == ALL hoặc type == null: Native SQL UNION ALL với phân trang chính xác
        return queryAllUnifiedDocuments(merchantId, storeId, transferAccess.readableTransferStoreIds(), hasCostPermission, pageable);
    }

    private Page<UnifiedStockDocumentDto> queryAllUnifiedDocuments(
            String merchantId,
            String storeId,
            List<String> readableTransferStoreIds,
            boolean hasCostPermission,
            Pageable pageable) {

        String countSql = """
                SELECT (
                    SELECT COUNT(*) FROM catalog_schema.stock_receipts r
                    WHERE r.merchant_id = :merchantId AND (:storeId IS NULL OR r.store_id = :storeId)
                ) + (
                    SELECT COUNT(*) FROM catalog_schema.stock_issue_vouchers v
                    WHERE v.merchant_id = :merchantId AND (:storeId IS NULL OR v.store_id = :storeId)
                ) + (
                    SELECT COUNT(*) FROM catalog_schema.stock_transfers t
                    WHERE t.merchant_id = :merchantId AND (:storeId IS NULL OR t.from_store_id = :storeId OR t.to_store_id = :storeId) AND (t.from_store_id IN (:readStoreIds) OR t.to_store_id IN (:readStoreIds))
                )
                """;

        Query countQuery = entityManager.createNativeQuery(countSql);
        countQuery.setParameter("merchantId", merchantId);
        countQuery.setParameter("storeId", storeId);
        countQuery.setParameter("readStoreIds", readableTransferStoreIds);
        long totalElements = ((Number) countQuery.getSingleResult()).longValue();

        if (totalElements == 0) {
            return Page.empty(pageable);
        }

        String dataSql = """
                SELECT document_id, document_type, document_number, store_id, target_store_id, status, notes, created_by_membership_id, created_at, total_qty, total_amt
                FROM (
                    SELECT r.receipt_id::text AS document_id, 'RECEIPT' AS document_type, r.receipt_no AS document_number, r.store_id AS store_id, NULL::text AS target_store_id, r.status::text AS status, r.notes, r.created_by_membership_id, r.created_at,
                           COALESCE((SELECT SUM(i.quantity_received) FROM catalog_schema.stock_receipt_items i WHERE i.receipt_id = r.receipt_id), 0) AS total_qty,
                           r.total_amount AS total_amt
                    FROM catalog_schema.stock_receipts r
                    WHERE r.merchant_id = :merchantId AND (:storeId IS NULL OR r.store_id = :storeId)
                    UNION ALL
                    SELECT v.voucher_id::text AS document_id, 'ISSUE' AS document_type, v.voucher_no AS document_number, v.store_id AS store_id, NULL::text AS target_store_id, v.status::text AS status, v.notes, v.created_by_membership_id, v.created_at,
                           COALESCE((SELECT SUM(i.quantity_issued) FROM catalog_schema.stock_issue_items i WHERE i.voucher_id = v.voucher_id), 0) AS total_qty,
                           0.00 AS total_amt
                    FROM catalog_schema.stock_issue_vouchers v
                    WHERE v.merchant_id = :merchantId AND (:storeId IS NULL OR v.store_id = :storeId)
                    UNION ALL
                    SELECT t.transfer_id::text AS document_id, 'TRANSFER' AS document_type, t.transfer_no AS document_number, t.from_store_id AS store_id, t.to_store_id AS target_store_id, t.status::text AS status, t.notes, t.created_by_membership_id, t.created_at,
                           COALESCE((SELECT SUM(i.quantity) FROM catalog_schema.stock_transfer_items i WHERE i.transfer_id = t.transfer_id), 0) AS total_qty,
                           0.00 AS total_amt
                    FROM catalog_schema.stock_transfers t
                    WHERE t.merchant_id = :merchantId AND (:storeId IS NULL OR t.from_store_id = :storeId OR t.to_store_id = :storeId) AND (t.from_store_id IN (:readStoreIds) OR t.to_store_id IN (:readStoreIds))
                ) AS unified_docs
                ORDER BY created_at DESC, document_id ASC
                LIMIT :limit OFFSET :offset
                """;

        Query dataQuery = entityManager.createNativeQuery(dataSql);
        dataQuery.setParameter("merchantId", merchantId);
        dataQuery.setParameter("storeId", storeId);
        dataQuery.setParameter("readStoreIds", readableTransferStoreIds);
        dataQuery.setParameter("limit", pageable.getPageSize());
        dataQuery.setParameter("offset", pageable.getOffset());

        @SuppressWarnings("unchecked")
        List<Object[]> rows = dataQuery.getResultList();

        Set<String> storeIds = new HashSet<>();
        Set<String> membershipIds = new HashSet<>();
        for (Object[] row : rows) {
            if ("TRANSFER".equals(row[1])) {
                transferAccess.requireTransferDocumentRead(merchantId, (String) row[3], (String) row[4]);
            }
            if (row[3] != null) storeIds.add((String) row[3]);
            if (row[4] != null) storeIds.add((String) row[4]);
            if (row[7] != null) membershipIds.add((String) row[7]);
        }

        Map<String, StoreQueryDto> storeMap = storeIds.isEmpty() ? Collections.emptyMap() : merchantQueryApi.findStoresByIds(storeIds);
        Map<String, MembershipQueryDto> membershipMap = membershipIds.isEmpty() ? Collections.emptyMap() : merchantQueryApi.findMembershipsByIds(membershipIds);

        List<UnifiedStockDocumentDto> dtos = new ArrayList<>();
        for (Object[] r : rows) {
            String docId = (String) r[0];
            StockDocumentType docType = StockDocumentType.valueOf((String) r[1]);
            String docNo = (String) r[2];
            String sid = (String) r[3];
            String targetSid = (String) r[4];
            String status = (String) r[5];
            String notes = (String) r[6];
            String createdBy = (String) r[7];

            LocalDateTime createdAt = null;
            if (r[8] instanceof Timestamp ts) {
                createdAt = ts.toLocalDateTime();
            } else if (r[8] instanceof LocalDateTime ldt) {
                createdAt = ldt;
            }

            BigDecimal totalQty = (r[9] instanceof BigDecimal b) ? b : (r[9] != null ? new BigDecimal(r[9].toString()) : BigDecimal.ZERO);
            BigDecimal rawTotalAmt = (r[10] instanceof BigDecimal b) ? b : (r[10] != null ? new BigDecimal(r[10].toString()) : null);
            BigDecimal totalAmt = (hasCostPermission && docType == StockDocumentType.RECEIPT) ? rawTotalAmt : null;

            String storeName = storeMap.containsKey(sid) ? storeMap.get(sid).storeName() : sid;
            String targetStoreName = targetSid != null && storeMap.containsKey(targetSid) ? storeMap.get(targetSid).storeName() : targetSid;
            String creatorName = createdBy != null && membershipMap.containsKey(createdBy) ? membershipMap.get(createdBy).membershipType() : createdBy;

            dtos.add(new UnifiedStockDocumentDto(
                    docId,
                    docType,
                    docNo,
                    sid,
                    storeName,
                    targetSid,
                    targetStoreName,
                    status,
                    0,
                    totalQty,
                    totalAmt,
                    notes,
                    createdBy,
                    creatorName,
                    createdAt
            ));
        }

        return new PageImpl<>(dtos, pageable, totalElements);
    }

    // =========================================================================
    // 3. HYDRATED STOCK DOCUMENT DETAIL (Zero N+1 & Field-Level Security)
    // =========================================================================

    @Transactional(readOnly = true)
    public UnifiedStockDocumentDetailDto getDocumentDetails(StockDocumentType type, String id) {
        String merchantId = type == StockDocumentType.RECEIPT
                ? receiptAccessPolicy.currentActor().merchantId()
                : type == StockDocumentType.TRANSFER ? transferAccess.requireTransferReadScope() : SecurityUtils.getCurrentMerchantId();

        if (type == StockDocumentType.TRANSFER) {
            StockTransfer transfer = stockTransferRepository.findByIdAndMerchantId(id, merchantId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu điều chuyển: " + id));
            transferAccess.requireTransferDocumentRead(transfer.getMerchantId(), transfer.getFromStoreId(), transfer.getToStoreId());

            Map<String, StoreQueryDto> stores = merchantQueryApi.findStoresByIds(List.of(transfer.getFromStoreId(), transfer.getToStoreId()));
            String fromName = stores.containsKey(transfer.getFromStoreId()) ? stores.get(transfer.getFromStoreId()).storeName() : transfer.getFromStoreId();
            String toName = stores.containsKey(transfer.getToStoreId()) ? stores.get(transfer.getToStoreId()).storeName() : transfer.getToStoreId();

            Set<String> productIds = transfer.getItems().stream().map(StockTransferItem::getMerchantProductId).collect(Collectors.toSet());
            Map<String, ProductSummaryDto> prodMap = productIds.isEmpty() ? Collections.emptyMap()
                    : merchantProductQueryApi.getProductSummariesByIds(productIds);

            List<StockDocumentItemDto> items = transfer.getItems().stream().map(i -> {
                ProductSummaryDto p = prodMap.get(i.getMerchantProductId());
                return new StockDocumentItemDto(
                        i.getId(),
                        i.getMerchantProductId(),
                        p != null ? p.name() : i.getMerchantProductId(),
                        p != null ? p.sku() : "-",
                        p != null ? p.unitCode() : "-",
                        i.getQuantity(),
                        null,
                        null,
                        null
                );
            }).toList();

            BigDecimal totalQty = items.stream().map(StockDocumentItemDto::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);

            return new UnifiedStockDocumentDetailDto(
                    transfer.getId(),
                    StockDocumentType.TRANSFER,
                    transfer.getTransferNo(),
                    transfer.getFromStoreId(),
                    fromName,
                    transfer.getToStoreId(),
                    toName,
                    transfer.getStatus().name(),
                    items.size(),
                    totalQty,
                    null,
                    transfer.getNotes(),
                    transfer.getCreatedByMembershipId(),
                    transfer.getCreatedByMembershipId(),
                    transfer.getCreatedAt(),
                    transfer.getUpdatedAt(),
                    items
            );
        }

        if (type == StockDocumentType.RECEIPT) {
            StockReceipt receipt = stockReceiptRepository.findByIdAndMerchantId(id, merchantId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu nhập kho: " + id));
            receiptAccessPolicy.requireStore(receipt.getMerchantId(), receipt.getStoreId(), CatalogPermissions.STOCK_DOCUMENT_HISTORY);
            boolean hasCostPermission = canViewCost(merchantId, receipt.getStoreId());

            String storeName = merchantQueryApi.findStoreById(receipt.getStoreId()).map(StoreQueryDto::storeName).orElse(receipt.getStoreId());

            Set<String> productIds = receipt.getItems().stream().map(StockReceiptItem::getMerchantProductId).collect(Collectors.toSet());
            Map<String, ProductSummaryDto> prodMap = productIds.isEmpty() ? Collections.emptyMap()
                    : merchantProductQueryApi.getProductSummariesByIds(productIds);

            List<StockDocumentItemDto> items = receipt.getItems().stream().map(i -> {
                ProductSummaryDto p = prodMap.get(i.getMerchantProductId());
                BigDecimal unitCost = hasCostPermission ? i.getUnitCost() : null;
                BigDecimal lineTotal = hasCostPermission ? i.getLineTotal() : null;
                return new StockDocumentItemDto(
                        i.getId(),
                        i.getMerchantProductId(),
                        p != null ? p.name() : i.getMerchantProductId(),
                        p != null ? p.sku() : "-",
                        p != null ? p.unitCode() : "-",
                        i.getQuantityReceived(),
                        unitCost,
                        lineTotal,
                        i.getNotes()
                );
            }).toList();

            BigDecimal totalQty = items.stream().map(StockDocumentItemDto::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal totalAmount = hasCostPermission
                    ? items.stream().map(StockDocumentItemDto::totalCost).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add)
                    : null;

            return new UnifiedStockDocumentDetailDto(
                    receipt.getId(),
                    StockDocumentType.RECEIPT,
                    receipt.getReceiptNo(),
                    receipt.getStoreId(),
                    storeName,
                    null,
                    null,
                    receipt.getStatus().name(),
                    items.size(),
                    totalQty,
                    totalAmount,
                    receipt.getNotes(),
                    receipt.getCreatedByMembershipId(),
                    receipt.getCreatedByMembershipId(),
                    receipt.getCreatedAt(),
                    receipt.getUpdatedAt(),
                    items
            );
        }

        if (type == StockDocumentType.ISSUE) {
            StockIssueVoucher voucher = stockIssueVoucherRepository.findByIdAndMerchantId(id, merchantId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu xuất kho: " + id));

            String storeName = merchantQueryApi.findStoreById(voucher.getStoreId()).map(StoreQueryDto::storeName).orElse(voucher.getStoreId());

            Set<String> productIds = voucher.getItems().stream().map(StockIssueItem::getMerchantProductId).collect(Collectors.toSet());
            Map<String, ProductSummaryDto> prodMap = productIds.isEmpty() ? Collections.emptyMap()
                    : merchantProductQueryApi.getProductSummariesByIds(productIds);

            List<StockDocumentItemDto> items = voucher.getItems().stream().map(i -> {
                ProductSummaryDto p = prodMap.get(i.getMerchantProductId());
                return new StockDocumentItemDto(
                        i.getId(),
                        i.getMerchantProductId(),
                        p != null ? p.name() : i.getMerchantProductId(),
                        p != null ? p.sku() : "-",
                        p != null ? p.unitCode() : "-",
                        i.getQuantityIssued(),
                        null,
                        null,
                        i.getReason()
                );
            }).toList();

            BigDecimal totalQty = items.stream().map(StockDocumentItemDto::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);

            return new UnifiedStockDocumentDetailDto(
                    voucher.getId(),
                    StockDocumentType.ISSUE,
                    voucher.getVoucherNo(),
                    voucher.getStoreId(),
                    storeName,
                    null,
                    null,
                    voucher.getStatus().name(),
                    items.size(),
                    totalQty,
                    null,
                    voucher.getNotes(),
                    voucher.getCreatedByMembershipId(),
                    voucher.getCreatedByMembershipId(),
                    voucher.getCreatedAt(),
                    voucher.getUpdatedAt(),
                    items
            );
        }

        throw new BusinessException("Loại chứng từ chưa được hỗ trợ xem chi tiết: " + type, HttpStatus.BAD_REQUEST);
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
}
