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
import com.posadvance.platform.order.internal.salesreturn.dto.response.ReturnRefundAllocationResponse;
import com.posadvance.platform.order.internal.salesreturn.dto.response.ReturnInspectionResponse;
import com.posadvance.platform.order.internal.salesreturn.entity.ReturnCase;
import com.posadvance.platform.order.internal.salesreturn.entity.ReturnCaseItem;
import com.posadvance.platform.order.internal.salesreturn.entity.ReturnCaseItemLotAllocation;
import com.posadvance.platform.order.internal.salesreturn.entity.ReturnInspection;
import com.posadvance.platform.order.internal.salesreturn.enums.FaultAttribution;
import com.posadvance.platform.order.internal.salesreturn.enums.ItemCondition;
import com.posadvance.platform.order.internal.salesreturn.enums.RefundStatus;
import com.posadvance.platform.order.internal.salesreturn.enums.ReturnDisposition;
import com.posadvance.platform.order.internal.salesreturn.enums.ReturnStatus;
import com.posadvance.platform.order.internal.salesreturn.repository.ReturnCaseItemLotAllocationRepository;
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
    private final ReturnCaseItemLotAllocationRepository lotAllocationRepository;
    private final com.posadvance.platform.order.internal.repository.OrderPaymentAllocationRepository paymentAllocationRepository;

    // 6A-5b: setter injection de khong doi constructor hien huu/test dung tay.
    private com.posadvance.platform.order.internal.salesreturn.repository.ReturnRefundAllocationRepository refundAllocationRepository;

    @Autowired(required = false)
    void refundAllocationContract(
            com.posadvance.platform.order.internal.salesreturn.repository.ReturnRefundAllocationRepository refundAllocationRepository) {
        this.refundAllocationRepository = refundAllocationRepository;
    }

    @Transactional
    public ReturnCaseResponse createReturnCase(CreateReturnCaseRequest request) {
        var actor = access.actor();
        String actorId = actor.membershipId();
        if (request == null || request.getOrderId() == null)
            throw bad("ORDER_ID_REQUIRED");

        Order order = orderRepository.findByIdWithLock(request.getOrderId())
                .orElseThrow(() -> ReturnAccessPolicy.denied());

        access.require(order.getMerchantId(), order.getStoreId(), order.getId().toString(), "SALES_RETURN_REQUEST_CREATE");
        requireOwnOrManager(order, actor, request.getReason());
        if (request.getItems() == null || request.getItems().isEmpty())
            throw bad("RETURN_ITEMS_REQUIRED");
        String clientRequestId = request.getClientRequestId() == null
                || request.getClientRequestId().isBlank() ? null : request.getClientRequestId().trim();
        if (clientRequestId != null && clientRequestId.length() > 128)
            throw bad("RETURN_CLIENT_REQUEST_ID_INVALID");
        String payloadHash = clientRequestId == null ? null : payloadHash(request);
        if (clientRequestId != null) {
            var existing = returnCaseRepository
                    .findByMerchantIdAndStoreIdAndRequestedByAndClientRequestId(
                            order.getMerchantId(), order.getStoreId(), actorId, clientRequestId);
            if (existing.isPresent()) {
                if (!payloadHash.equals(existing.get().getRequestPayloadHash()))
                    throw conflict("RETURN_IDEMPOTENCY_CONFLICT");
                return mapToResponse(existing.get());
            }
        }
        if (request.getEvidences() != null && !request.getEvidences().isEmpty())
            throw bad("USE_AUTHORIZED_EVIDENCE_UPLOAD_AFTER_CREATE");
        Set<UUID> uniqueLines = new HashSet<>();

        // BCR-03: đơn ghi nợ chưa thu đủ (AWAITING_PAYMENT + DEBT) cũng trả được;
        // quyết toán bằng giảm phải thu thay vì chi tiền mặt.
        boolean debtOrder = order.getStatus() == OrderStatus.AWAITING_PAYMENT && hasDebtPart(order);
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
            // 6A-5a: requestedQty la so don vi ban; ton/lo/COGS dung baseQty.
            var unitSnapshot = ReturnQuantityPlanner.snapshot(
                    orderItem.getSellingUnit(), orderItem.getSellingQuantity(),
                    orderItem.getConversionFactor(), orderItem.getBaseUnit(),
                    orderItem.getBaseQuantity(), orderItem.getQuantity());
            BigDecimal requestedBaseQty = ReturnQuantityPlanner.baseQuantity(
                    itemReq.getRequestedQty(), unitSnapshot.conversionRate());
            var priorItems = returnCaseItemRepository.findByOrderItemId(orderItem.getId());
            BigDecimal priorBaseQty = priorItems.stream()
                    .map(i -> i.getRequestedBaseQty() != null ? i.getRequestedBaseQty()
                            : ReturnQuantityPlanner.baseQuantity(i.getRequestedQty(),
                                    unitSnapshot.conversionRate()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal originalBaseQty = orderItem.getBaseQuantity() != null
                    ? orderItem.getBaseQuantity()
                    : ReturnQuantityPlanner.baseQuantity(orderItem.getQuantity(),
                            unitSnapshot.conversionRate());
            if (priorBaseQty.add(requestedBaseQty).compareTo(originalBaseQty) > 0)
                throw bad("RETURN_EXCEEDS_ORIGINAL_BASE_QUANTITY");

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

            // Thieu chung cu gia von khong chan tra hang: unitCost NULL +
            // canh bao MISSING_COST_EVIDENCE, khong ep ve 0 (Owner 7.10).
            boolean service = "SERVICE".equals(orderItem.getProductKind());
            BigDecimal unitCost = service || orderItem.getBaseCogs() == null
                    || orderItem.getBaseCogs().signum() < 0 ? null : orderItem.getBaseCogs();
            String costEvidenceStatus = service ? "NOT_APPLICABLE"
                    : unitCost == null ? "MISSING_COST_EVIDENCE" : "VERIFIED";
            var allocations = orderLotAllocationRepository.findByOrderItemId(orderItem.getId()).stream()
                    .sorted(Comparator
                            .comparing(com.posadvance.platform.order.internal.entity.OrderLotAllocation::getCreatedAt,
                                    Comparator.nullsLast(Comparator.naturalOrder()))
                            .thenComparing(com.posadvance.platform.order.internal.entity.OrderLotAllocation::getAllocationId))
                    .toList();
            Map<String, BigDecimal> priorByLot = new HashMap<>();
            if (!priorItems.isEmpty()) {
                var priorIds = priorItems.stream().map(ReturnCaseItem::getId).toList();
                var priorLotPlans = lotAllocationRepository
                        .findByReturnCaseItemIdInOrderByLotIdAsc(priorIds);
                Set<UUID> withLotPlan = new HashSet<>();
                for (var priorLot : priorLotPlans) {
                    priorByLot.merge(priorLot.getLotId(), priorLot.getBaseQuantity(), BigDecimal::add);
                    withLotPlan.add(priorLot.getReturnCaseItem().getId());
                }
                // Dong cu chua co bang phan bo lo: lotId + requestedBaseQty
                // (fallback requestedQty vi duong cu coi no la so co so).
                for (var prior : priorItems) {
                    if (prior.getLotId() != null && !withLotPlan.contains(prior.getId())) {
                        priorByLot.merge(prior.getLotId(),
                                prior.getRequestedBaseQty() != null
                                        ? prior.getRequestedBaseQty() : prior.getRequestedQty(),
                                BigDecimal::add);
                    }
                }
            }
            var lotPlans = ReturnQuantityPlanner.planLots(requestedBaseQty,
                    allocations.stream().map(a -> new ReturnQuantityPlanner.LotPlan(
                            a.getLotId(), a.getAllocatedQty(), a.getUnitCost())).toList(),
                    priorByLot, itemReq.getLotId());
            String lotId = lotPlans.size() == 1 ? lotPlans.get(0).lotId() : null;

            ReturnCaseItem caseItem = ReturnCaseItem.builder()
                    .id(UUID.randomUUID())
                    .configurationId(orderItem.getConfigurationId()).orderItemId(orderItem.getId())
                    .merchantProductId(orderItem.getMerchantProductId())
                    .lotId(lotId)
                    .requestedQty(itemReq.getRequestedQty())
                    .receivedQty(BigDecimal.ZERO)
                    .unitPrice(orderItem.getUnitPrice())
                    .unitCost(unitCost)
                    .soldUnitCode(unitSnapshot.soldUnitCode())
                    .conversionRate(unitSnapshot.conversionRate())
                    .baseUnitCode(unitSnapshot.baseUnitCode())
                    .requestedBaseQty(requestedBaseQty)
                    .receivedBaseQty(BigDecimal.ZERO)
                    .costEvidenceStatus(costEvidenceStatus)
                    .lineTotal(lineTotal)
                    .disposition(ReturnDisposition.PENDING)
                    .build();
            caseItem.setLotAllocations(new ArrayList<>(lotPlans.stream().map(plan ->
                    ReturnCaseItemLotAllocation.builder()
                            .id(UUID.randomUUID()).returnCaseItem(caseItem)
                            .lotId(plan.lotId()).baseQuantity(plan.baseQuantity())
                            .unitCost(plan.unitCost()).build()).toList()));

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
                .clientRequestId(clientRequestId)
                .requestPayloadHash(payloadHash)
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

        var actor = access.require(c.getMerchantId(), c.getStoreId(), caseId.toString(), "SALES_RETURN_REQUEST_CREATE");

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

        // BCR-03: so bo chi la de xuat, chua thuc nhan vao kho nen chua
        // ghi hoan COGS. Ghi nhan COGS o inspect cuoi khi RESTOCK posted.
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
        access.require(observed.getMerchantId(), observed.getStoreId(), caseId.toString(), "SALES_RETURN_INSPECT");
        // Order -> ReturnCase -> immutable SALE -> balance; never acquire Order after
        // Inventory locks.
        Order original = orderRepository.findByIdWithLock(observed.getOrderId())
                .orElseThrow(ReturnAccessPolicy::denied);
        ReturnCase c = returnCaseRepository.findByIdWithLock(caseId).orElseThrow(ReturnAccessPolicy::denied);
        if (!original.getId().equals(c.getOrderId()) || !original.getMerchantId().equals(c.getMerchantId())
                || !original.getStoreId().equals(c.getStoreId()))
            throw ReturnAccessPolicy.denied();
        boolean debtOriginal = original.getStatus() == OrderStatus.AWAITING_PAYMENT
                && hasDebtPart(original);
        if (original.getStatus() != OrderStatus.PAID && original.getStatus() != OrderStatus.COMPLETED && !debtOriginal)
            throw conflict("ORIGINAL_ORDER_NOT_PAID");
        var actor = access.require(c.getMerchantId(), c.getStoreId(), caseId.toString(), "SALES_RETURN_INSPECT");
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
            // 6A-5a: hoan kho theo baseQty + phan bo tung lo goc; revertSale
            // idempotent theo case+item va chi hoan lo khi plan con hieu luc.
            BigDecimal receivedBaseQty = receivedBaseQty(item);
            var lotPlans = item.getLotAllocations() == null ? List.<ReturnCaseItemLotAllocation>of()
                    : item.getLotAllocations();
            if (item.getUnitCost() != null && item.getUnitCost().signum() > 0
                    && salesPosting == null)
                throw conflict("RETURN_POSTING_UNAVAILABLE");
            var result = inventoryReservationApi.revertSale(PosSaleRevertRequest.builder()
                    .orderId(c.getOrderId().toString()).merchantId(c.getMerchantId()).storeId(c.getStoreId())
                    .idempotencyKey("RETURN_RESTOCK_" + c.getId() + "_" + item.getId())
                    .items(List.of(PosSaleDeductItemRequest.builder().orderItemId(item.getOrderItemId().toString())
                            .merchantProductId(item.getMerchantProductId()).quantity(receivedBaseQty)
                            .unitCost(item.getUnitCost())
                            .unitCode(item.getSoldUnitCode())
                            .transactionQuantity(item.getRequestedQty())
                            .conversionRate(item.getConversionRate())
                            .baseUnitCode(item.getBaseUnitCode())
                            .build()))
                    .lotAllocations(lotPlans.stream().map(plan ->
                            com.posadvance.platform.inventory.api.dto.LotAllocationResultDto.builder()
                                    .lotId(plan.getLotId())
                                    .merchantProductId(item.getMerchantProductId())
                                    .orderItemId(item.getOrderItemId().toString())
                                    .allocatedQty(plan.getBaseQuantity())
                                    .unitCost(plan.getUnitCost())
                                    .build()).toList())
                    .build());
            if (result == null || !List.of("SUCCESS", "BYPASS_UNTRACKED", "IDEMPOTENT_SKIPPED")
                    .contains(result.getStatus()))
                throw conflict("STOCK_RETURN_NOT_CONFIRMED");
            // COGS chi ghi khi hang RESTOCK thuc nhan; thieu chung cu thi
            // giu NULL + canh bao tren item, khong ghi so 0 gia.
            if ("SUCCESS".equals(result.getStatus())
                    && item.getUnitCost() != null && item.getUnitCost().signum() > 0) {
                salesPosting.postSalesReturnCogsReversal(
                        c.getMerchantId(), c.getStoreId(), c.getId().toString(),
                        item.getId().toString(), c.getOrderId().toString(),
                        receivedBaseQty.multiply(item.getUnitCost())
                                .setScale(4, RoundingMode.HALF_UP),
                        actor.membershipId(),
                        LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")));
            }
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
        item.setReceivedBaseQty(receivedBaseQty(item));
        returnCaseItemRepository.saveAndFlush(item);
        // Trang thai tra theo tung dong don vi ban, khong cong Lon voi Thung.
        boolean anyReceived = false;
        boolean allReceived = true;
        for (var line : originalLines) {
            BigDecimal lineReceived = returnCaseItemRepository
                    .sumReceivedQtyByOrderItemId(line.getId());
            if (lineReceived != null && lineReceived.signum() > 0) anyReceived = true;
            if (lineReceived == null || lineReceived.compareTo(line.getQuantity()) < 0)
                allReceived = false;
            if (lineReceived != null && lineReceived.compareTo(line.getQuantity()) > 0)
                throw conflict("RETURN_RECEIPT_QUANTITY_UNVERIFIED");
        }
        if (!anyReceived)
            throw conflict("RETURN_RECEIPT_QUANTITY_UNVERIFIED");
        original.setReturnStatus(allReceived ? "FULLY_RETURNED" : "PARTIALLY_RETURNED");
        orderRepository.save(original); // payment lifecycle/status is intentionally unchanged
        ReturnWorkflow.refresh(c);
        return mapToResponse(returnCaseRepository.save(c));
    }

    private void requireOwnOrManager(Order order,
                                     com.posadvance.platform.common.context.CurrentActorContext actor,
                                     String reason) {
        if (actor.keycloakUserId().equals(order.getCashierKeycloakUserId())) return;
        // Quan ly xu ly don cua thu ngan khac: quyen store-wide + ly do + audit
        // (requestedBy/reason tren case). Thu ngan khong co quyen nay bi chan.
        access.requireAction(order.getMerchantId(), order.getStoreId(),
                order.getStoreId(), "ORDER_READ_STORE", "STORE");
        if (reason == null || reason.isBlank())
            throw bad("RETURN_MANAGER_REASON_REQUIRED");
    }

    private boolean hasDebtPart(Order order) {
        if (order.getPaymentMethod() != null && "DEBT".equals(order.getPaymentMethod().name()))
            return true;
        return paymentAllocationRepository.findByOrderIdOrderBySequenceNoAsc(order.getId())
                .stream().anyMatch(a -> a.getPaymentMethod() != null
                        && "DEBT".equals(a.getPaymentMethod().name()));
    }

    private BigDecimal receivedBaseQty(ReturnCaseItem item) {
        if (item.getRequestedBaseQty() != null) return item.getRequestedBaseQty();
        if (item.getConversionRate() != null)
            return ReturnQuantityPlanner.baseQuantity(item.getRequestedQty(), item.getConversionRate());
        return item.getRequestedQty();
    }

    private static String payloadHash(CreateReturnCaseRequest request) {
        var items = request.getItems() == null ? List.<CreateReturnItemRequest>of()
                : request.getItems().stream()
                        .sorted(Comparator.comparing(i -> String.valueOf(i.getOrderItemId())))
                        .toList();
        String canonical = request.getOrderId() + "|" + request.getReason() + "|"
                + Boolean.TRUE.equals(request.getRefundRequested()) + "|"
                + items.stream().map(i -> i.getOrderItemId() + ":"
                        + (i.getRequestedQty() == null ? "null"
                                : i.getRequestedQty().stripTrailingZeros().toPlainString())
                        + ":" + i.getLotId()).reduce("", (a, b) -> a + ";" + b);
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest
                    .getInstance("SHA-256")
                    .digest(canonical.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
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
                    .soldUnitCode(it.getSoldUnitCode())
                    .conversionRate(it.getConversionRate())
                    .baseUnitCode(it.getBaseUnitCode())
                    .requestedBaseQty(it.getRequestedBaseQty())
                    .receivedBaseQty(it.getReceivedBaseQty())
                    .costEvidenceStatus(it.getCostEvidenceStatus())
                    .lotAllocations(it.getLotAllocations() == null ? List.of()
                            : it.getLotAllocations().stream()
                                    .map(a -> new ReturnCaseItemResponse.LotAllocation(
                                            a.getLotId(), a.getBaseQuantity(), a.getUnitCost()))
                                    .toList())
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
                .clientRequestId(rc.getClientRequestId())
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
                .refundAllocations(refundAllocationRepository == null ? List.of()
                        : refundAllocationRepository.findByReturnCaseIdOrderBySequenceNoAsc(rc.getId())
                                .stream().map(ReturnRefundAllocationResponse::from).toList())
                .items(itemResponses)
                .build();
    }
}
