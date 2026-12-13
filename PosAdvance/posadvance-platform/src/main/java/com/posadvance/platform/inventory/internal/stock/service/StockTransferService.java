package com.posadvance.platform.inventory.internal.stock.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.exception.ResourceNotFoundException;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryBalance;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryMovement;
import com.posadvance.platform.inventory.internal.inventory.enums.MovementType;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryBalanceRepository;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryMovementRepository;
import com.posadvance.platform.inventory.internal.inventory.service.InventoryBalanceService;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.inventory.internal.stock.dto.request.StockTransferItemRequest;
import com.posadvance.platform.inventory.internal.stock.dto.request.StockTransferRequest;
import com.posadvance.platform.inventory.internal.stock.dto.response.StockTransferItemResponse;
import com.posadvance.platform.inventory.internal.stock.dto.response.StockTransferResponse;
import com.posadvance.platform.inventory.internal.stock.entity.StockTransfer;
import com.posadvance.platform.inventory.internal.stock.entity.StockTransferItem;
import com.posadvance.platform.inventory.internal.stock.enums.StockTransferStatus;
import com.posadvance.platform.inventory.internal.stock.repository.StockTransferRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class StockTransferService {
    private org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductConfigurationApi> configurationsProvider;
    @org.springframework.beans.factory.annotation.Autowired public void configurations(org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductConfigurationApi> configurations){this.configurationsProvider=configurations;}


    private final StockTransferRepository transferRepository;
    private final InventoryBalanceRepository balanceRepository;
    private final InventoryMovementRepository movementRepository;
    private final InventoryBalanceService balanceService;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.catalog.api.CatalogApi> catalogApiProvider;

    /**
     * Lấy bean CatalogApi thật do module sở hữu cung cấp.
     *
     * <p>BLOCKED_DECISION: contract này chưa có implementation đã chốt nguồn
     * dữ liệu/tenant scope, nên consumer chỉ giữ ObjectProvider để Spring
     * context khởi động được. Thiếu bean (hoặc có nhiều bean) thì dừng ngay
     * tại điểm dùng với lỗi 503 CATALOG_PROVIDER_UNAVAILABLE: không trả dữ liệu giả, không bỏ qua
     * kiểm tra tenant/permission và không để NullPointerException che lỗi.
     * Khi module sở hữu có implementation thật, helper này tự nhận bean đó.</p>
     */
    private com.posadvance.platform.catalog.api.CatalogApi catalogApi() {
        com.posadvance.platform.catalog.api.CatalogApi provider = catalogApiProvider == null ? null : catalogApiProvider.getIfUnique();
        if (provider == null) {
            throw new BusinessException("CATALOG_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return provider;
    }

    /**
     * Lấy bean ProductConfigurationApi thật do module sở hữu cung cấp.
     *
     * <p>BLOCKED_DECISION: contract này chưa có implementation đã chốt nguồn
     * dữ liệu/tenant scope, nên consumer chỉ giữ ObjectProvider để Spring
     * context khởi động được. Thiếu bean (hoặc có nhiều bean) thì dừng ngay
     * tại điểm dùng với lỗi 503 PRODUCT_CONFIGURATION_PROVIDER_UNAVAILABLE: không trả dữ liệu giả, không bỏ qua
     * kiểm tra tenant/permission và không để NullPointerException che lỗi.
     * Khi module sở hữu có implementation thật, helper này tự nhận bean đó.</p>
     */
    private com.posadvance.platform.product.api.ProductConfigurationApi configurations() {
        com.posadvance.platform.product.api.ProductConfigurationApi provider = configurationsProvider == null ? null : configurationsProvider.getIfUnique();
        if (provider == null) {
            throw new BusinessException("PRODUCT_CONFIGURATION_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return provider;
    }

    private final com.posadvance.platform.common.context.CurrentActorContextProvider actors;
    private final com.posadvance.platform.authorization.api.AuthorizationApi authorization;
    private final com.posadvance.platform.merchant.api.merchant.MerchantQueryApi merchants;

    @Transactional
    public StockTransferResponse createTransfer(StockTransferRequest request) {
        String merchantId = requireMerchantActor().merchantId();
        if (request.getFromStoreId().equals(request.getToStoreId())) {
            throw new BusinessException("Chi nhánh xuất và chi nhánh nhận không được trùng nhau", HttpStatus.BAD_REQUEST);
        }

        requireAction(merchantId, request.getFromStoreId(), request.getToStoreId(),
                CatalogPermissions.STOCK_TRANSFER_MANAGEMENT, request.getFromStoreId(), null);
        if (transferRepository.existsByMerchantIdAndTransferNo(merchantId, request.getTransferNo())) {
            throw new BusinessException("Số phiếu chuyển '" + request.getTransferNo() + "' đã tồn tại", HttpStatus.CONFLICT);
        }

        StockTransfer transfer = StockTransfer.builder()
                .merchantId(merchantId)
                .fromStoreId(request.getFromStoreId())
                .toStoreId(request.getToStoreId())
                .transferNo(request.getTransferNo())
                .status(StockTransferStatus.DRAFT)
                .notes(request.getNotes())
                .createdByMembershipId(requireMerchantActor().membershipId())
                .build();

        var sourceConfig=new java.util.TreeMap<String,com.posadvance.platform.product.api.ProductConfigurationApi.Snapshot>();
        var targetConfig=new java.util.TreeMap<String,com.posadvance.platform.product.api.ProductConfigurationApi.Snapshot>();
        for(var product:request.getItems().stream().map(StockTransferItemRequest::getMerchantProductId).distinct().sorted().toList()){
            var source=configurations().pinCurrent(merchantId,request.getFromStoreId(),product);var target=configurations().pinCurrent(merchantId,request.getToStoreId(),product);
            if(!source.unitCode().equals(target.unitCode()) || source.trackingMode()!=target.trackingMode())throw new BusinessException("TRANSFER_CONFIGURATION_CONVERSION_REQUIRED",HttpStatus.CONFLICT);
            sourceConfig.put(product,source);targetConfig.put(product,target);
        }
        for (StockTransferItemRequest itemReq : request.getItems()) {
            StockTransferItem item = StockTransferItem.builder()
                    .merchantProductId(itemReq.getMerchantProductId())
                    .quantity(itemReq.getQuantity())
                    .notes(itemReq.getNotes())
                    .build();
            item.setConfigurationId(sourceConfig.get(item.getMerchantProductId()).id());item.setTargetConfigurationId(targetConfig.get(item.getMerchantProductId()).id());
            transfer.addItem(item);
        }

        StockTransfer saved = transferRepository.save(transfer);
        log.info("Merchant {} tạo phiếu chuyển kho DRAFT {} từ {} sang {}",
                merchantId, saved.getTransferNo(), saved.getFromStoreId(), saved.getToStoreId());
        return mapToResponse(saved);
    }

    @Transactional
    public StockTransferResponse dispatchTransfer(String id) {
        String merchantId = requireMerchantActor().merchantId();
        StockTransfer transfer = transferRepository.findForUpdate(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu chuyển với ID: " + id));
        requireAction(transfer.getMerchantId(), transfer.getFromStoreId(), transfer.getToStoreId(),
                CatalogPermissions.STOCK_TRANSFER_DISPATCH, transfer.getFromStoreId(), transfer.getId());

        if (transfer.getStatus() != StockTransferStatus.DRAFT) {
            throw new BusinessException("TRANSFER_ALREADY_DISPATCHED: Phiếu chuyển không ở trạng thái DRAFT", HttpStatus.BAD_REQUEST);
        }

        for(var item:orderedItems(transfer))if(item.getConfigurationId()!=null)configurations().requirePinned(merchantId,transfer.getFromStoreId(),item.getMerchantProductId(),item.getConfigurationId());
        LocalDateTime dispatchedAt = LocalDateTime.now();

        for (StockTransferItem item : orderedItems(transfer)) {
            String productId = item.getMerchantProductId();
            InventoryBalance balance = balanceRepository.findForSaleUpdate(transfer.getFromStoreId(), productId)
                    .orElseThrow(() -> new BusinessException("INSUFFICIENT_STOCK: Sản phẩm " + productId + " không có tại kho xuất", HttpStatus.BAD_REQUEST));

            validateBalance(balance, transfer.getMerchantId(), transfer.getFromStoreId(), productId);

            if (balance.getOnHandQty().compareTo(item.getQuantity()) < 0) {
                throw new BusinessException("INSUFFICIENT_STOCK: Sản phẩm " + productId + " không đủ tồn kho tại kho xuất (còn: "
                        + balance.getOnHandQty() + ", cần: " + item.getQuantity() + ")", HttpStatus.BAD_REQUEST);
            }

            int updated = balanceRepository.atomicDeductStock(balance.getId(), item.getQuantity());
            if (updated == 0) {
                throw new BusinessException("INSUFFICIENT_STOCK: Xung đột đồng thời khi xuất kho điều chuyển sản phẩm " + productId, HttpStatus.BAD_REQUEST);
            }

            String idempotencyKey = "TRANSFER_OUT_" + transfer.getId() + "_" + item.getId();
            InventoryMovement movement = InventoryMovement.builder()
                    .merchantId(merchantId)
                    .storeId(transfer.getFromStoreId())
                    .merchantProductId(productId)
                    .configurationId(item.getConfigurationId()).movementType(MovementType.TRANSFER_OUT)
                    .quantityDelta(item.getQuantity().negate())
                    .sourceType("STOCK_TRANSFER")
                    .sourceId(transfer.getId())
                    .sourceLineId(item.getId())
                    .unitCost(balance.getAverageUnitCost())
                    .occurredAt(dispatchedAt)
                    .createdByMembershipId(requireMerchantActor().membershipId())
                    .idempotencyKey(idempotencyKey)
                    .build();

            movementRepository.save(movement);
        }

        transfer.setStatus(StockTransferStatus.IN_TRANSIT);
        transfer.setDispatchedByMembershipId(requireMerchantActor().membershipId());
        transfer.setDispatchedAt(dispatchedAt);
        StockTransfer saved = transferRepository.save(transfer);

        log.info("Phiếu chuyển kho {} đã xuất hàng (IN_TRANSIT)", saved.getTransferNo());
        return mapToResponse(saved);
    }

    @Transactional
    public StockTransferResponse receiveTransfer(String id) {
        String merchantId = requireMerchantActor().merchantId();
        StockTransfer transfer = transferRepository.findForUpdate(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu chuyển với ID: " + id));
        requireAction(transfer.getMerchantId(), transfer.getFromStoreId(), transfer.getToStoreId(),
                CatalogPermissions.STOCK_TRANSFER_RECEIVING, transfer.getToStoreId(), transfer.getId());

        if (transfer.getStatus() != StockTransferStatus.IN_TRANSIT) {
            throw new BusinessException("TRANSFER_ALREADY_RECEIVED: Phiếu chuyển không ở trạng thái IN_TRANSIT", HttpStatus.BAD_REQUEST);
        }

        for(var item:orderedItems(transfer))if(item.getTargetConfigurationId()!=null)configurations().requirePinned(merchantId,transfer.getToStoreId(),item.getMerchantProductId(),item.getTargetConfigurationId());
        LocalDateTime receivedAt = LocalDateTime.now();

        List<StockTransferItem> items = orderedItems(transfer);
        Map<String, InventoryMovement> originals = originalDispatches(transfer, items);
        for (StockTransferItem item : items) {
            String productId = item.getMerchantProductId();
            InventoryMovement original = originals.get(item.getId());
            InventoryBalance balance = balanceService.getOrCreateBalance(merchantId, transfer.getToStoreId(), productId);
            addAtOriginalCost(balance, transfer, item, transfer.getToStoreId(), original);

            String idempotencyKey = "TRANSFER_IN_" + transfer.getId() + "_" + item.getId();
            InventoryMovement movement = InventoryMovement.builder()
                    .merchantId(merchantId)
                    .storeId(transfer.getToStoreId())
                    .merchantProductId(productId)
                    .configurationId(item.getTargetConfigurationId()).movementType(MovementType.TRANSFER_IN)
                    .quantityDelta(item.getQuantity())
                    .sourceType("STOCK_TRANSFER")
                    .sourceId(transfer.getId())
                    .sourceLineId(item.getId())
                    .unitCost(original.getUnitCost())
                    .occurredAt(receivedAt)
                    .createdByMembershipId(requireMerchantActor().membershipId())
                    .idempotencyKey(idempotencyKey)
                    .build();

            movementRepository.save(movement);
        }

        transfer.setStatus(StockTransferStatus.RECEIVED);
        transfer.setReceivedByMembershipId(requireMerchantActor().membershipId());
        transfer.setReceivedAt(receivedAt);
        StockTransfer saved = transferRepository.save(transfer);

        log.info("Phiếu chuyển kho {} đã nhận hàng thành công tại {}", saved.getTransferNo(), saved.getToStoreId());
        return mapToResponse(saved);
    }

    @Transactional
    public StockTransferResponse cancelTransfer(String id) {
        String merchantId = requireMerchantActor().merchantId();
        StockTransfer transfer = transferRepository.findForUpdate(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu chuyển với ID: " + id));
        String action = transfer.getStatus() == StockTransferStatus.DRAFT
                || (transfer.getStatus() == StockTransferStatus.CANCELLED && transfer.getDispatchedAt() == null)
                ? CatalogPermissions.STOCK_TRANSFER_MANAGEMENT : CatalogPermissions.STOCK_TRANSFER_REVERSAL;
        requireAction(transfer.getMerchantId(), transfer.getFromStoreId(), transfer.getToStoreId(),
                action, transfer.getFromStoreId(), transfer.getId());
        if (transfer.getStatus() == StockTransferStatus.CANCELLED)
            throw new BusinessException("TRANSFER_ALREADY_CANCELLED", HttpStatus.BAD_REQUEST);

        if (transfer.getStatus() == StockTransferStatus.RECEIVED) {
            throw new BusinessException("Không thể hủy phiếu chuyển đã RECEIVED. Vui lòng tạo phiếu điều chuyển ngược lại", HttpStatus.BAD_REQUEST);
        }

        if (transfer.getStatus() != StockTransferStatus.DRAFT && transfer.getStatus() != StockTransferStatus.IN_TRANSIT)
            throw new BusinessException("TRANSFER_INVALID_STATE", HttpStatus.BAD_REQUEST);

        if (transfer.getStatus() == StockTransferStatus.IN_TRANSIT) {
            // Hoàn lại kho xuất
            List<StockTransferItem> items = orderedItems(transfer);
            Map<String, InventoryMovement> originals = originalDispatches(transfer, items);
            for (StockTransferItem item : items) {
                String productId = item.getMerchantProductId();
                InventoryMovement original = originals.get(item.getId());
                InventoryBalance balance = balanceService.getOrCreateBalance(merchantId, transfer.getFromStoreId(), productId);
                addAtOriginalCost(balance, transfer, item, transfer.getFromStoreId(), original);

                String idempotencyKey = "TRANSFER_CANCEL_" + transfer.getId() + "_" + item.getId();
                InventoryMovement movement = InventoryMovement.builder()
                        .merchantId(merchantId)
                        .storeId(transfer.getFromStoreId())
                        .merchantProductId(productId)
                        .configurationId(item.getTargetConfigurationId()).movementType(MovementType.TRANSFER_IN)
                        .quantityDelta(item.getQuantity())
                        .sourceType("STOCK_TRANSFER")
                        .sourceId(transfer.getId())
                        .sourceLineId(item.getId())
                        .unitCost(original.getUnitCost())
                        .configurationId(original.getConfigurationId()).reversalOfMovementId(original.getId())
                        .occurredAt(LocalDateTime.now())
                        .createdByMembershipId(requireMerchantActor().membershipId())
                        .idempotencyKey(idempotencyKey)
                        .build();

                movementRepository.save(movement);
            }
        }

        transfer.setStatus(StockTransferStatus.CANCELLED);
        StockTransfer saved = transferRepository.save(transfer);
        return mapToResponse(saved);
    }

    @Transactional(readOnly = true)
    public StockTransferResponse getTransferById(String id) {
        String merchantId = requireMerchantActor().merchantId();
        StockTransfer transfer = transferRepository.findByIdAndMerchantId(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu chuyển với ID: " + id));
        requireTransferDocumentRead(transfer.getMerchantId(), transfer.getFromStoreId(), transfer.getToStoreId());
        return mapToResponse(transfer);
    }

    @Transactional(readOnly = true)
    public Page<StockTransferResponse> getTransfers(Pageable pageable) {
        return getReadableTransfers(null, null, null, pageable).map(this::mapToResponse);
    }

    @Transactional(readOnly = true)
    public Page<StockTransfer> getReadableTransfers(String fromStoreId, String toStoreId,
            StockTransferStatus status, Pageable pageable) {
        return searchReadableTransfers(fromStoreId, toStoreId, null, status, pageable);
    }

    @Transactional(readOnly = true)
    public Page<StockTransfer> getReadableTransfersRelatedTo(String storeId, Pageable pageable) {
        return searchReadableTransfers(null, null, storeId, null, pageable);
    }

    private Page<StockTransfer> searchReadableTransfers(String fromStoreId, String toStoreId, String relatedStoreId,
            StockTransferStatus status, Pageable pageable) {
        String merchantId = requireTransferReadScope();
        List<String> stores = readableTransferStoreIds();
        String from = filterStore(merchantId, fromStoreId), to = filterStore(merchantId, toStoreId);
        String related = filterStore(merchantId, relatedStoreId);
        Page<StockTransfer> page = transferRepository.findReadableTransfers(merchantId, stores, from, to, related, status, pageable);
        page.forEach(t -> requireTransferDocumentRead(t.getMerchantId(), t.getFromStoreId(), t.getToStoreId()));
        return page;
    }

    public String requireTransferReadScope() {
        var actor = requireMerchantActor();
        requirePermission(actor.merchantId(), CatalogPermissions.STOCK_DOCUMENT_HISTORY);
        return actor.merchantId();
    }

    public List<String> readableTransferStoreIds() {
        String merchantId = requireTransferReadScope();
        List<String> allowed = merchants.findStoresByMerchantId(merchantId).stream()
                .filter(s -> merchantId.equals(s.merchantId()) && "ACTIVE".equals(s.status()))
                .map(s -> s.storeId()).distinct()
                .filter(id -> allowedAt(merchantId, id, CatalogPermissions.STOCK_DOCUMENT_HISTORY, null)).sorted().toList();
        if (allowed.isEmpty()) throw transferDenied();
        return allowed;
    }

    public void requireTransferDocumentRead(String merchantId, String fromStoreId, String toStoreId) {
        requireOwnedStores(merchantId, fromStoreId, toStoreId);
        requirePermission(merchantId, CatalogPermissions.STOCK_DOCUMENT_HISTORY);
        if (!allowedAt(merchantId, fromStoreId, CatalogPermissions.STOCK_DOCUMENT_HISTORY, null)
                && !allowedAt(merchantId, toStoreId, CatalogPermissions.STOCK_DOCUMENT_HISTORY, null)) throw transferDenied();
    }

    private com.posadvance.platform.common.context.CurrentActorContext requireMerchantActor() {
        var actor = actors.current();
        if (actor == null || actor.keycloakUserId() == null || actor.keycloakUserId().isBlank()
                || actor.merchantId() == null || actor.merchantId().isBlank()
                || actor.membershipId() == null || actor.membershipId().isBlank()) throw transferDenied();
        return actor;
    }

    private boolean matches(com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto decision,
            com.posadvance.platform.common.context.CurrentActorContext actor) {
        return decision != null && decision.allowed() && actor.merchantId().equals(decision.merchantId())
                && actor.membershipId().equals(decision.membershipId());
    }

    private void requirePermission(String merchantId, String action) {
        var actor = requireMerchantActor();
        if (!actor.merchantId().equals(merchantId)
                || !matches(authorization.checkPermission(merchantId, actor.keycloakUserId(), action), actor)) throw transferDenied();
    }

    private boolean allowedAt(String merchantId, String storeId, String action, String documentId) {
        var actor = requireMerchantActor();
        if (!actor.merchantId().equals(merchantId) || storeId == null || storeId.isBlank()
                || !merchants.isStoreActive(merchantId, storeId)) return false;
        return matches(authorization.authorize(action, "INVENTORY", documentId, merchantId, storeId), actor)
                && matches(authorization.checkStoreAccess(actor.keycloakUserId(), storeId), actor);
    }

    private void requireAction(String merchantId, String fromStoreId, String toStoreId,
            String action, String resourceStoreId, String documentId) {
        requireOwnedStores(merchantId, fromStoreId, toStoreId);
        requirePermission(merchantId, action);
        if (!allowedAt(merchantId, resourceStoreId, action, documentId)) throw transferDenied();
    }

    private void requireOwnedStores(String merchantId, String fromStoreId, String toStoreId) {
        if (!requireMerchantActor().merchantId().equals(merchantId)
                || fromStoreId == null || fromStoreId.isBlank() || toStoreId == null || toStoreId.isBlank()
                || !merchants.isStoreActive(merchantId, fromStoreId)
                || !merchants.isStoreActive(merchantId, toStoreId)) throw transferDenied();
    }

    private String filterStore(String merchantId, String value) {
        if (value == null || value.isBlank()) return null;
        if (!merchants.isStoreActive(merchantId, value)) throw transferDenied();
        return value;
    }

    private BusinessException transferDenied() {
        return new BusinessException("STOCK_TRANSFER_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    private List<StockTransferItem> orderedItems(StockTransfer transfer) {
        Set<String> lineIds = new HashSet<>();
        for (StockTransferItem item : transfer.getItems()) {
            if (item == null || item.getId() == null || !lineIds.add(item.getId())
                    || item.getMerchantProductId() == null || item.getMerchantProductId().isBlank()
                    || item.getQuantity() == null || item.getQuantity().signum() <= 0
                    || item.getQuantity().stripTrailingZeros().scale() > 4) {
                throw new BusinessException("TRANSFER_INVALID_LINE", HttpStatus.CONFLICT);
            }
        }
        // Physical inventory locks follow product identity, never request/display order.
        return transfer.getItems().stream().sorted(Comparator.comparing(StockTransferItem::getMerchantProductId)
                .thenComparing(StockTransferItem::getId)).toList();
    }

    private Map<String, InventoryMovement> originalDispatches(StockTransfer transfer, List<StockTransferItem> items) {
        Map<String, InventoryMovement> result = new HashMap<>();
        // Validate the entire document before the first balance write. Never infer legacy cost.
        for (StockTransferItem item : items) {
            InventoryMovement original = movementRepository.findByIdempotencyKey(
                    "TRANSFER_OUT_" + transfer.getId() + "_" + item.getId()).orElseThrow(() ->
                    new BusinessException("TRANSFER_DISPATCH_EVIDENCE_MISSING", HttpStatus.CONFLICT));
            if (original.getId() == null || !Objects.equals(transfer.getMerchantId(), original.getMerchantId())
                    || !Objects.equals(transfer.getFromStoreId(), original.getStoreId())
                    || !Objects.equals(item.getMerchantProductId(), original.getMerchantProductId())
                    || !"STOCK_TRANSFER".equals(original.getSourceType())
                    || !Objects.equals(transfer.getId(), original.getSourceId())
                    || !Objects.equals(item.getId(), original.getSourceLineId())
                    || original.getMovementType() != MovementType.TRANSFER_OUT
                    || original.getQuantityDelta() == null
                    || original.getQuantityDelta().compareTo(item.getQuantity().negate()) != 0
                    || original.getUnitCost() == null || original.getUnitCost().signum() < 0) {
                throw new BusinessException("TRANSFER_DISPATCH_EVIDENCE_INVALID", HttpStatus.CONFLICT);
            }
            result.put(item.getId(), original);
        }
        return result;
    }

    private void validateBalance(InventoryBalance balance, String merchantId, String storeId, String productId) {
        if (!Objects.equals(merchantId, balance.getMerchantId()) || !Objects.equals(storeId, balance.getStoreId())
                || !Objects.equals(productId, balance.getMerchantProductId())
                || balance.getOnHandQty() == null || balance.getOnHandQty().signum() < 0
                || balance.getAverageUnitCost() == null || balance.getAverageUnitCost().signum() < 0) {
            throw new BusinessException("TRANSFER_BALANCE_INVALID", HttpStatus.CONFLICT);
        }
    }

    private void addAtOriginalCost(InventoryBalance balance, StockTransfer transfer, StockTransferItem item,
            String storeId, InventoryMovement original) {
        validateBalance(balance, transfer.getMerchantId(), storeId, item.getMerchantProductId());
        if (balanceRepository.atomicReturnAtCost(balance.getId(), transfer.getMerchantId(), storeId,
                item.getQuantity(), original.getUnitCost()) != 1) {
            throw new BusinessException("TRANSFER_BALANCE_CONFLICT", HttpStatus.CONFLICT);
        }
    }

    private StockTransferResponse mapToResponse(StockTransfer transfer) {
        List<String> productIds = transfer.getItems().stream()
                .map(StockTransferItem::getMerchantProductId)
                .distinct()
                .collect(Collectors.toList());

        Map<String, ProductSummaryDto> productMap = catalogApi().getProductSummariesByIds(productIds);

        List<StockTransferItemResponse> itemResponses = transfer.getItems().stream()
                .map(item -> {
                    ProductSummaryDto product = productMap.get(item.getMerchantProductId());
                    return StockTransferItemResponse.builder()
                            .id(item.getId())
                            .merchantProductId(item.getMerchantProductId())
                            .productName(product != null ? product.name() : null)
                            .sku(product != null ? product.sku() : null)
                            .unitCode(product != null ? product.unitCode() : null)
                            .quantity(item.getQuantity())
                            .notes(item.getNotes())
                            .createdAt(item.getCreatedAt())
                            .build();
                })
                .collect(Collectors.toList());

        return StockTransferResponse.builder()
                .id(transfer.getId())
                .merchantId(transfer.getMerchantId())
                .fromStoreId(transfer.getFromStoreId())
                .toStoreId(transfer.getToStoreId())
                .transferNo(transfer.getTransferNo())
                .status(transfer.getStatus())
                .notes(transfer.getNotes())
                .createdByMembershipId(transfer.getCreatedByMembershipId())
                .dispatchedByMembershipId(transfer.getDispatchedByMembershipId())
                .receivedByMembershipId(transfer.getReceivedByMembershipId())
                .dispatchedAt(transfer.getDispatchedAt())
                .receivedAt(transfer.getReceivedAt())
                .createdAt(transfer.getCreatedAt())
                .items(itemResponses)
                .build();
    }
}
