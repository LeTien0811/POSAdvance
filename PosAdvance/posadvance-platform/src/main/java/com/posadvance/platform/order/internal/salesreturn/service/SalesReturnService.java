package com.posadvance.platform.order.internal.salesreturn.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.ProductRestockPolicyApi;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;

import com.posadvance.platform.order.internal.salesreturn.dto.request.PreliminaryInspectionRequest;
import com.posadvance.platform.order.internal.salesreturn.dto.response.ReturnEvidenceResponse;
import com.posadvance.platform.inventory.api.InventoryReservationApi;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductItemRequest;
import com.posadvance.platform.inventory.api.dto.PosSaleRevertRequest;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.order.internal.entity.Order;
import com.posadvance.platform.order.internal.entity.OrderItem;
import com.posadvance.platform.order.internal.enums.OrderStatus;
import com.posadvance.platform.order.internal.repository.OrderItemRepository;
import com.posadvance.platform.order.internal.repository.OrderLotAllocationRepository;
import com.posadvance.platform.order.internal.repository.OrderRepository;
import com.posadvance.platform.order.internal.salesreturn.dto.request.CreateReturnCaseRequest;
import com.posadvance.platform.order.internal.salesreturn.dto.request.CreateReturnItemRequest;
import com.posadvance.platform.order.internal.salesreturn.dto.request.InspectReturnItemRequest;
import com.posadvance.platform.order.internal.salesreturn.dto.response.ReturnCaseItemResponse;
import com.posadvance.platform.order.internal.salesreturn.dto.response.ReturnCaseResponse;
import com.posadvance.platform.order.internal.salesreturn.dto.response.ReturnInspectionResponse;
import com.posadvance.platform.order.internal.salesreturn.entity.ReturnCase;
import com.posadvance.platform.order.internal.salesreturn.entity.ReturnCaseItem;
import com.posadvance.platform.order.internal.salesreturn.entity.ReturnInspection;
import com.posadvance.platform.order.internal.salesreturn.enums.FaultAttribution;
import com.posadvance.platform.order.internal.salesreturn.enums.ItemCondition;
import com.posadvance.platform.order.internal.salesreturn.enums.RefundStatus;
import com.posadvance.platform.order.internal.salesreturn.enums.ReturnDisposition;
import com.posadvance.platform.order.internal.salesreturn.enums.ReturnStatus;
import com.posadvance.platform.order.internal.salesreturn.repository.ReturnCaseItemRepository;
import com.posadvance.platform.order.internal.salesreturn.repository.ReturnCaseRepository;
import com.posadvance.platform.order.internal.salesreturn.repository.ReturnEvidenceRepository;
import com.posadvance.platform.order.internal.salesreturn.repository.ReturnInspectionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.posadvance.platform.accounting.api.SalesPostingApi;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;

@Service
@Slf4j
@RequiredArgsConstructor
public class SalesReturnService {

    private final ObjectProvider<ProductRestockPolicyApi> restockPolicies;
    private final SalesPostingApi salesPosting;
    private final ReturnAccessPolicy access;
    private final MerchantQueryApi merchants;
    private final ReturnCaseRepository returnCaseRepository;
    private final ReturnCaseItemRepository returnCaseItemRepository;
    private final ReturnInspectionRepository returnInspectionRepository;
    private final ReturnEvidenceRepository returnEvidenceRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderLotAllocationRepository orderLotAllocationRepository;
    private final InventoryReservationApi inventoryReservationApi;

    @Transactional
    public ReturnCaseResponse createReturnCase(CreateReturnCaseRequest request) {
        var actor = access.actor();
        String actorId = actor.membershipId();
        if (request == null || request.getOrderId() == null)
            throw bad("ORDER_ID_REQUIRED");

        Order order = orderRepository.findByIdWithLock(request.getOrderId())
                .orElseThrow(() -> ReturnAccessPolicy.denied());

        access.require(order.getMerchantId(), order.getStoreId(), order.getId().toString(), "ORDER_RETURN_REQUEST");
        if (request.getItems() == null || request.getItems().isEmpty())
            throw bad("RETURN_ITEMS_REQUIRED");
        if (request.getEvidences() != null && !request.getEvidences().isEmpty())
            throw bad("USE_AUTHORIZED_EVIDENCE_UPLOAD_AFTER_CREATE");
        Set<UUID> uniqueLines = new HashSet<>();

        // BCR-03: đơn ghi nợ chưa thu đủ (AWAITING_PAYMENT + DEBT) cũng trả được;
        // quyết toán bằng giảm phải thu thay vì chi tiền mặt.
        boolean debtOrder = order.getStatus() == OrderStatus.AWAITING_PAYMENT
                && order.getPaymentMethod() != null && "DEBT".equals(order.getPaymentMethod().name());
        if (order.getStatus() != OrderStatus.PAID && order.getStatus() != OrderStatus.COMPLETED && !debtOrder) {
            throw new BusinessException(
                    "Chỉ có thể tạo yêu cầu trả hàng cho đơn hàng đã thanh toán (PAID). Trạng thái hiện tại: "
                            + order.getStatus(),
                    HttpStatus.BAD_REQUEST);
        }

        UUID caseId = UUID.randomUUID();
        String returnNo = "RET-" + System.currentTimeMillis() + "-" + (int) (Math.random() * 900 + 100);

        boolean refundRequested = Boolean.TRUE.equals(request.getRefundRequested());
        BigDecimal totalRequestedAmount = BigDecimal.ZERO;
        List<ReturnCaseItem> caseItems = new ArrayList<>();

        for (CreateReturnItemRequest itemReq : request.getItems()) {
            if (itemReq == null || itemReq.getOrderItemId() == null || !uniqueLines.add(itemReq.getOrderItemId())
                    || itemReq.getRequestedQty() == null || itemReq.getRequestedQty().signum() <= 0
                    || itemReq.getRequestedQty().scale() > 4)
                throw bad("INVALID_OR_DUPLICATE_RETURN_LINE");
            OrderItem orderItem = orderItemRepository.findById(itemReq.getOrderItemId())
                    .orElseThrow(() -> new BusinessException(
                            "Không tìm thấy mục hàng trong đơn: " + itemReq.getOrderItemId(), HttpStatus.BAD_REQUEST));

            if (!orderItem.getOrder().getId().equals(order.getId())) {
                throw new BusinessException(
                        "Mục hàng " + itemReq.getOrderItemId() + " không thuộc đơn hàng " + order.getId(),
                        HttpStatus.BAD_REQUEST);
            }

            BigDecimal previouslyReturned = returnCaseItemRepository.sumReturnedQtyByOrderItemId(orderItem.getId());
            BigDecimal remainingReturnable = orderItem.getQuantity().subtract(previouslyReturned);

            if (itemReq.getRequestedQty().compareTo(remainingReturnable) > 0) {
                throw new BusinessException(
                        "Số lượng yêu cầu trả (" + itemReq.getRequestedQty()
                                + ") vượt quá số lượng còn lại có thể trả (" + remainingReturnable + ") của sản phẩm: "
                                + orderItem.getProductName(),
                        HttpStatus.BAD_REQUEST);
            }

            BigDecimal lineDiscountPerUnit = BigDecimal.ZERO;
            if (orderItem.getAllocatedOrderDiscount() != null
                    && orderItem.getQuantity().compareTo(BigDecimal.ZERO) > 0) {
                lineDiscountPerUnit = orderItem.getAllocatedOrderDiscount().divide(orderItem.getQuantity(), 4,
                        RoundingMode.HALF_UP);
            }
            BigDecimal effectiveUnitPrice = orderItem.getUnitPrice().subtract(lineDiscountPerUnit);
            BigDecimal lineTotal = itemReq.getRequestedQty().multiply(effectiveUnitPrice).setScale(4,
                    RoundingMode.HALF_UP);
            totalRequestedAmount = totalRequestedAmount.add(lineTotal);

            String lotId = null;
            BigDecimal unitCost = orderItem.getBaseCogs();
            if (unitCost == null || unitCost.signum() < 0)
                throw conflict("ORIGINAL_COST_EVIDENCE_MISSING");
            var allocations = orderLotAllocationRepository.findByOrderItemId(orderItem.getId());
            if (allocations.size() > 1)
                throw conflict("MULTI_LOT_RETURN_REQUIRES_STOCK_RECEIPT_CONTRACT");
            if (!allocations.isEmpty()) {
                var original = allocations.get(0);
                lotId = original.getLotId();
                if (itemReq.getRequestedQty().compareTo(original.getAllocatedQty()) > 0)
                    throw bad("RETURN_EXCEEDS_ORIGINAL_LOT_ALLOCATION");
            }
            if (itemReq.getLotId() != null && !itemReq.getLotId().equals(lotId))
                throw bad("LOT_NOT_IN_ORIGINAL_SALE");

            ReturnCaseItem caseItem = ReturnCaseItem.builder()
                    .id(UUID.randomUUID())
                    .configurationId(orderItem.getConfigurationId()).orderItemId(orderItem.getId())
                    .merchantProductId(orderItem.getMerchantProductId())
                    .lotId(lotId)
                    .requestedQty(itemReq.getRequestedQty())
                    .receivedQty(BigDecimal.ZERO)
                    .unitPrice(orderItem.getUnitPrice())
                    .unitCost(unitCost)
                    .lineTotal(lineTotal)
                    .disposition(ReturnDisposition.PENDING)
                    .build();

            caseItems.add(caseItem);
        }

        ReturnCase returnCase = ReturnCase.builder()
                .id(caseId)
                .returnNo(returnNo)
                .orderId(order.getId())
                .merchantId(order.getMerchantId())
                .storeId(order.getStoreId())
                .returnStatus(ReturnStatus.REQUESTED)
                .refundStatus(refundRequested ? RefundStatus.PENDING_APPROVAL : RefundStatus.NOT_REQUESTED)
                .refundRequested(refundRequested)
                .requestedAmount(totalRequestedAmount)
                .approvedRefundAmount(BigDecimal.ZERO)
                .actualRefundedAmount(BigDecimal.ZERO)
                .requestedBy(actorId)
                .reason(request.getReason())
                .requestedAt(LocalDateTime.now())
                .build();

        for (ReturnCaseItem item : caseItems) {
            item.setReturnCase(returnCase);
        }
        returnCase.setItems(caseItems);

        ReturnCase savedCase = returnCaseRepository.save(returnCase);

        log.info("Khởi tạo yêu cầu trả hàng thành công: returnNo={}, orderId={}, requestedAmount={}",
                returnNo, order.getId(), totalRequestedAmount);

        return mapToResponse(savedCase);
    }

    @Transactional
    public ReturnCaseResponse recordPreliminary(
            UUID caseId,
            UUID itemId,
            PreliminaryInspectionRequest request) {
        access.actor();
        ReturnCase c = returnCaseRepository.findByIdWithLock(caseId).orElseThrow(ReturnAccessPolicy::denied);

        var actor = access.require(c.getMerchantId(), c.getStoreId(), caseId.toString(), "ORDER_RETURN_REQUEST");

        ReturnCaseItem item = item(c, itemId);

        if (ReturnWorkflow.frozen(c) || !List.of("PENDING", "PRELIMINARY").contains(item.getDispositionStatus()))
            throw conflict("RETURN_EVIDENCE_FROZEN");
        if (request == null)
            throw bad("PRELIMINARY_INSPECTION_REQUIRED");
        validateInspection(request.getCondition(), request.getFaultType());

        if (request.getSuggestedDisposition() == ReturnDisposition.RESTOCK
                && request.getCondition() != ItemCondition.GOOD) {
            throw bad("UNSAFE_RESTOCK_SUGGESTION");
        }

        ReturnDisposition disposition = request.getSuggestedDisposition();

        // BCR-03 COGS theo sự kiện thực nhận: chỉ RESTOCK đã nhập kho thật mới
        // hoàn giá vốn, idempotent theo case+item, cùng transaction inspect.
        if (disposition == ReturnDisposition.RESTOCK && item.getUnitCost() != null
                && item.getUnitCost().signum() > 0) {
            if (salesPosting == null) {
                throw conflict("RETURN_POSTING_UNAVAILABLE");
            }

            salesPosting.postSalesReturnCogsReversal(
                    c.getMerchantId(),
                    c.getStoreId(),
                    c.getId().toString(),
                    item.getId().toString(),
                    c.getOrderId().toString(),
                    item.getRequestedQty().multiply(item.getUnitCost())
                            .setScale(4, RoundingMode.HALF_UP),
                    actor.membershipId(),
                    LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")));
        }
        ReturnInspection inspection = inspection(item, actor.membershipId(), request.getCondition(),
                request.getFaultType(), request.getNotes());
        item.setInspection(inspection);
        inspection.setCustomerReportedAt(request.getCustomerReportedAt());
        inspection.setSuggestedDisposition(request.getSuggestedDisposition());
        returnInspectionRepository.save(inspection);
        item.setDispositionStatus("PRELIMINARY");
        returnCaseItemRepository.save(item);
        return mapToResponse(c);
    }

    @Transactional
    public ReturnCaseResponse inspectItem(UUID caseId, UUID itemId, InspectReturnItemRequest request) {
        access.actor();
        ReturnCase observed = returnCaseRepository.findById(caseId).orElseThrow(ReturnAccessPolicy::denied);
        access.require(observed.getMerchantId(), observed.getStoreId(), caseId.toString(), "ORDER_RETURN_INSPECTION");
        // Order -> ReturnCase -> immutable SALE -> balance; never acquire Order after
        // Inventory locks.
        Order original = orderRepository.findByIdWithLock(observed.getOrderId())
                .orElseThrow(ReturnAccessPolicy::denied);
        ReturnCase c = returnCaseRepository.findByIdWithLock(caseId).orElseThrow(ReturnAccessPolicy::denied);
        if (!original.getId().equals(c.getOrderId()) || !original.getMerchantId().equals(c.getMerchantId())
                || !original.getStoreId().equals(c.getStoreId()))
            throw ReturnAccessPolicy.denied();
        boolean debtOriginal = original.getStatus() == OrderStatus.AWAITING_PAYMENT
                && original.getPaymentMethod() != null && "DEBT".equals(original.getPaymentMethod().name());
        if (original.getStatus() != OrderStatus.PAID && original.getStatus() != OrderStatus.COMPLETED && !debtOriginal)
            throw conflict("ORIGINAL_ORDER_NOT_PAID");
        var actor = access.require(c.getMerchantId(), c.getStoreId(), caseId.toString(), "ORDER_RETURN_INSPECTION");
        ReturnCaseItem item = item(c, itemId);
        if (request == null)
            throw bad("FINAL_INSPECTION_REQUIRED");
        validateInspection(request.getCondition(), request.getFaultType());
        ReturnDisposition disposition = request.getDisposition();
        if (disposition == null)
            throw bad("EXPLICIT_STOCK_DISPOSITION_REQUIRED");
        if (disposition == ReturnDisposition.RESTOCK && request.getCondition() != ItemCondition.GOOD)
            throw bad("UNSAFE_RESTOCK_CONDITION");
        if (disposition == ReturnDisposition.PENDING)
            throw bad("USE_PRELIMINARY_INSPECTION");
        if (!List.of("PENDING", "PRELIMINARY").contains(item.getDispositionStatus())) {
            // Exact duplicate final inspection is read-only. Different decisions require a
            // separate correction workflow.
            var i = item.getInspection();
            if (i != null && i.getCondition() == request.getCondition() && i.getFaultType() == request.getFaultType()
                    && item.getDisposition() == disposition && Objects.equals(i.getNotes(), request.getNotes())
                    && (request.getReceivedQty() == null
                            || request.getReceivedQty().compareTo(item.getReceivedQty()) == 0))
                return mapToResponse(c);
            throw conflict("DISPOSITION_ALREADY_CONFIRMED");
        }
        if (request.getReceivedQty() == null || request.getReceivedQty().signum() <= 0
                || request.getReceivedQty().compareTo(item.getRequestedQty()) != 0)
            throw conflict("VERIFIED_FULL_RECEIPT_QUANTITY_REQUIRED");
        if (ReturnWorkflow.frozen(c) && item.getInspection() != null &&
                (item.getInspection().getCondition() != request.getCondition()
                        || item.getInspection().getFaultType() != request.getFaultType()
                        || !Objects.equals(item.getInspection().getNotes(), request.getNotes())))
            throw conflict("APPROVED_INSPECTION_EVIDENCE_FROZEN");
        var originalLines = orderItemRepository.findByOrderId(original.getId());
        if (originalLines.isEmpty()
                || originalLines.stream().anyMatch(l -> l.getQuantity() == null || l.getQuantity().signum() <= 0))
            throw conflict("ORIGINAL_ORDER_LINES_MISSING");
        BigDecimal purchased = originalLines.stream().map(OrderItem::getQuantity).reduce(BigDecimal.ZERO,
                BigDecimal::add);
        if (disposition == ReturnDisposition.RESTOCK) {
            ProductRestockPolicyApi.Decision decision;
            try {
                var policy = restockPolicies.getIfAvailable();
                decision = policy == null ? null
                        : policy.evaluate(c.getMerchantId(), c.getStoreId(), item.getMerchantProductId());
            } catch (RuntimeException ex) {
                throw conflict("PRODUCT_RESTOCK_POLICY_UNVERIFIED");
            }
            if (decision == null || !decision.allowed() || !c.getMerchantId().equals(decision.merchantId())
                    || !c.getStoreId().equals(decision.storeId())
                    || !item.getMerchantProductId().equals(decision.merchantProductId())
                    || decision.policyVersion() == null || decision.policyVersion().isBlank())
                throw conflict("PRODUCT_RESTOCK_POLICY_UNVERIFIED");
            item.setRestockPolicyVersion(decision.policyVersion());
            // Existing revertSale restores lot allocations even on a replay; do NOT use it
            // for LOT returns
            // until Stock-owned partial return-receipt and allocation finality are
            // verified.
            if (item.getLotId() != null)
                throw conflict("LOT_RESTOCK_REQUIRES_VERIFIED_STOCK_RETURN_RECEIPT");
            var result = inventoryReservationApi.revertSale(PosSaleRevertRequest.builder()
                    .orderId(c.getOrderId().toString()).merchantId(c.getMerchantId()).storeId(c.getStoreId())
                    .idempotencyKey("RETURN_RESTOCK_" + c.getId() + "_" + item.getId())
                    .items(List.of(PosSaleDeductItemRequest.builder().orderItemId(item.getOrderItemId().toString())
                            .merchantProductId(item.getMerchantProductId()).quantity(item.getRequestedQty())
                            .unitCost(item.getUnitCost()).build()))
                    .build());
            if (result == null || !List.of("SUCCESS", "BYPASS_UNTRACKED").contains(result.getStatus()))
                throw conflict("STOCK_RETURN_NOT_CONFIRMED");
        }
        ReturnInspection inspection = inspection(item, actor.membershipId(), request.getCondition(),
                request.getFaultType(), request.getNotes());
        item.setInspection(inspection);
        item.setDisposition(disposition);
        item.setDispositionStatus(disposition == ReturnDisposition.RESTOCK ? "RESTOCK_POSTED"
                : disposition == ReturnDisposition.QUARANTINE ? "QUARANTINED" : "DISPOSAL_PENDING");
        item.setDispositionConfirmedBy(actor.membershipId());
        item.setDispositionConfirmedAt(LocalDateTime.now());
        item.setDispositionNotes(request.getNotes());
        item.setReceivedQty(item.getRequestedQty());
        returnCaseItemRepository.saveAndFlush(item);
        BigDecimal received = returnCaseItemRepository.sumReceivedQtyByOrderId(original.getId());
        if (received == null || received.signum() <= 0 || received.compareTo(purchased) > 0)
            throw conflict("RETURN_RECEIPT_QUANTITY_UNVERIFIED");
        original.setReturnStatus(received.compareTo(purchased) == 0 ? "FULLY_RETURNED" : "PARTIALLY_RETURNED");
        orderRepository.save(original); // payment lifecycle/status is intentionally unchanged
        ReturnWorkflow.refresh(c);
        return mapToResponse(returnCaseRepository.save(c));
    }

    private ReturnInspection inspection(ReturnCaseItem item, String actor, ItemCondition condition,
            FaultAttribution fault, String notes) {
        ReturnInspection i = item.getInspection();
        if (i == null)
            i = ReturnInspection.builder().id(UUID.randomUUID()).returnCaseItem(item).build();
        i.setCondition(condition);
        i.setFaultType(fault);
        i.setNotes(notes);
        i.setInspectorMembershipId(actor);
        i.setInspectedAt(LocalDateTime.now());
        return returnInspectionRepository.save(i);
    }

    private static void validateInspection(ItemCondition condition, FaultAttribution fault) {
        if (condition == null || fault == null)
            throw bad("CONDITION_AND_FAULT_REQUIRED");
    }

    static ReturnCaseItem item(ReturnCase c, UUID id) {
        return c.getItems().stream().filter(i -> i.getId().equals(id)).findFirst()
                .orElseThrow(ReturnAccessPolicy::denied);
    }

    static BusinessException bad(String code) {
        return new BusinessException(code, HttpStatus.BAD_REQUEST);
    }

    static BusinessException conflict(String code) {
        return new BusinessException(code, HttpStatus.CONFLICT);
    }

    @Transactional(readOnly = true)
    public ReturnCaseResponse getReturnCase(UUID id) {
        access.actor();
        ReturnCase c = returnCaseRepository.findById(id).orElseThrow(ReturnAccessPolicy::denied);
        access.read(c.getMerchantId(), c.getStoreId(), id.toString());
        return mapToResponse(c);
    }

    @Transactional(readOnly = true)
    public Page<ReturnCaseResponse> listReturnCases(String storeId, Pageable pageable) {
        var actor = access.actor();
        if (pageable.isUnpaged() || pageable.getPageSize() > 100)
            throw bad("BOUNDED_PAGINATION_REQUIRED");
        if (storeId != null && !storeId.isBlank()) {
            access.read(actor.merchantId(), storeId, storeId);
            return returnCaseRepository
                    .findByMerchantIdAndStoreIdOrderByRequestedAtDesc(actor.merchantId(), storeId, pageable)
                    .map(this::mapToResponse);
        }
        var stores = merchants.findStoresByMerchantId(actor.merchantId()).stream()
                .map(s -> s.storeId()).filter(id -> {
                    try {
                        access.read(actor.merchantId(), id, id);
                        return true;
                    } catch (BusinessException denied) {
                        return false;
                    }
                }).toList();
        if (stores.isEmpty())
            return Page.empty(pageable);
        return returnCaseRepository.findByMerchantIdAndStoreIdIn(actor.merchantId(), stores, pageable)
                .map(this::mapToResponse);
    }

    // Phần còn phải chi tiền = đã duyệt - đã giảm công nợ (không âm).
    static java.math.BigDecimal remainingRefund(ReturnCase rc) {
        var approved = rc.getApprovedRefundAmount() == null ? java.math.BigDecimal.ZERO : rc.getApprovedRefundAmount();
        var adjusted = rc.getDebtAdjustedAmount() == null ? java.math.BigDecimal.ZERO : rc.getDebtAdjustedAmount();
        var remaining = approved.subtract(adjusted);
        return remaining.signum() < 0 ? java.math.BigDecimal.ZERO : remaining;
    }

    public ReturnCaseResponse mapToResponse(ReturnCase rc) {
        List<ReturnCaseItemResponse> itemResponses = rc.getItems().stream().map(it -> {
            ReturnInspectionResponse inspResponse = null;
            if (it.getInspection() != null) {
                inspResponse = ReturnInspectionResponse.builder()
                        .id(it.getInspection().getId())
                        .preliminary("PRELIMINARY".equals(it.getDispositionStatus()))
                        .suggestedDisposition(it.getInspection().getSuggestedDisposition() == null ? null
                                : it.getInspection().getSuggestedDisposition().name())
                        .condition(it.getInspection().getCondition().name())
                        .faultType(it.getInspection().getFaultType().name())
                        .inspectorMembershipId(it.getInspection().getInspectorMembershipId())
                        .notes(it.getInspection().getNotes())
                        .inspectedAt(it.getInspection().getInspectedAt())
                        .customerReportedAt(it.getInspection().getCustomerReportedAt())
                        .build();
            }
            return ReturnCaseItemResponse.builder()
                    .id(it.getId())
                    .orderItemId(it.getOrderItemId())
                    .merchantProductId(it.getMerchantProductId())
                    .lotId(it.getLotId())
                    .requestedQty(it.getRequestedQty())
                    .receivedQty(it.getReceivedQty())
                    .unitPrice(it.getUnitPrice())
                    .unitCost(it.getUnitCost())
                    .lineTotal(it.getLineTotal())
                    .disposition(it.getDisposition().name())
                    .dispositionStatus(it.getDispositionStatus()).restockPolicyVersion(it.getRestockPolicyVersion())
                    .dispositionConfirmedBy(it.getDispositionConfirmedBy())
                    .dispositionConfirmedAt(it.getDispositionConfirmedAt()).dispositionNotes(it.getDispositionNotes())
                    .inspection(inspResponse)
                    .build();
        }).toList();

        return ReturnCaseResponse.builder()
                .id(rc.getId())
                .returnNo(rc.getReturnNo())
                .orderId(rc.getOrderId())
                .merchantId(rc.getMerchantId())
                .storeId(rc.getStoreId())
                .returnStatus(rc.getReturnStatus().name())
                .refundStatus(rc.getRefundStatus().name())
                .refundRequested(rc.isRefundRequested())
                .requestedAmount(rc.getRequestedAmount())
                .approvedRefundAmount(rc.getApprovedRefundAmount())
                .actualRefundedAmount(rc.getActualRefundedAmount())
                .debtAdjustedAmount(
                        rc.getDebtAdjustedAmount() == null ? java.math.BigDecimal.ZERO : rc.getDebtAdjustedAmount())
                .remainingRefundAmount(remainingRefund(rc))
                .requestedBy(rc.getRequestedBy())
                .approvedBy(rc.getApprovedBy()).approvalNotes(rc.getApprovalNotes()).rejectedAt(rc.getRejectedAt())
                .disbursedBy(rc.getDisbursedBy()).disbursedAt(rc.getDisbursedAt())
                .refundTransactionId(rc.getRefundTransactionId()).refundShiftId(rc.getRefundShiftId())
                .disbursementBlockReason(rc.getDisbursementBlockReason())
                .refundMethod(rc.getRefundMethod()).refundMoneyAccountId(rc.getRefundMoneyAccountId())
                .refundExternalReference(rc.getRefundExternalReference())
                .rejectedBy(rc.getRejectedBy())
                .rejectionReason(rc.getRejectionReason())
                .reason(rc.getReason())
                .requestedAt(rc.getRequestedAt())
                .approvedAt(rc.getApprovedAt())
                .completedAt(rc.getCompletedAt())
                .evidences(returnEvidenceRepository.findByReturnCaseId(rc.getId()).stream()
                        .map(e -> ReturnEvidenceResponse.builder()
                                .id(e.getId()).returnCaseId(e.getReturnCaseId())
                                .returnCaseItemId(e.getReturnCaseItemId())
                                .evidenceType(e.getEvidenceType())
                                .fileUrl(e.getStorageKey() == null ? null
                                        : "/api/v1/returns/" + rc.getId() + "/evidences/" + e.getId() + "/content")
                                .fileSize(e.getFileSize()).contentType(e.getContentType()).fileHash(e.getFileHash())
                                .uploadedBy(e.getUploadedBy()).uploadedAt(e.getUploadedAt()).build())
                        .toList())
                .items(itemResponses)
                .build();
    }
}
