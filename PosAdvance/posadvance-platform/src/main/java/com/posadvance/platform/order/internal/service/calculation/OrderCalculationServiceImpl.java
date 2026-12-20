package com.posadvance.platform.order.internal.service.calculation;

import com.posadvance.platform.accounting.api.tax.*;
import com.posadvance.platform.catalog.api.dto.PriceBatchQuoteRequest;
import com.posadvance.platform.catalog.api.dto.PriceBatchQuoteResponse;
import com.posadvance.platform.catalog.api.dto.PriceQuoteResponse;
import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.catalog.api.price.PriceCalculationApi;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.exception.ResourceNotFoundException;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.order.api.OrderCalculationService;
import com.posadvance.platform.order.api.dto.calculation.*;
import com.posadvance.platform.order.internal.entity.Order;
import com.posadvance.platform.order.internal.entity.OrderItem;
import com.posadvance.platform.order.internal.enums.OrderItemType;
import com.posadvance.platform.order.internal.enums.OrderStatus;
import com.posadvance.platform.order.internal.exception.StoreAccessDeniedException;
import com.posadvance.platform.order.internal.repository.OrderRepository;
import com.posadvance.platform.order.internal.service.discount.DiscountAllocationResult;
import com.posadvance.platform.order.internal.service.discount.DiscountableLine;
import com.posadvance.platform.order.internal.service.discount.OrderDiscountAllocationService;
import com.posadvance.platform.order.internal.service.idempotency.OrderIdempotencyService;
import com.posadvance.platform.order.internal.service.snapshot.OrderSnapshotPersistenceService;
import com.posadvance.platform.order.internal.service.statemachine.OrderStateMachine;
import com.posadvance.platform.order.internal.util.OrderCodeGenerator;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Production-grade implementation of OrderCalculationService orchestrating:
 * 1. Store & Catalog product validation (active status, merchant ownership, store overrides).
 * 2. 5-Tier Price Resolution & automatic promotion evaluation via PricingFacade.
 * 3. Proportional, conservation-enforced order-level discount allocation.
 * 4. Accounting Tax Core statutory VAT determination under Law 48/2024/QH15.
 * 5. Atomic Order, OrderItem & Tax Snapshot persistence under transactional idempotency control.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderCalculationServiceImpl implements OrderCalculationService {

    private final MerchantQueryApi merchantQueryApi;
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

    private final PriceCalculationApi priceCalculationApi;
    private final OrderDiscountAllocationService discountAllocationService;
    private final TaxCalculationFacade taxCalculationFacade;
    private final OrderRepository orderRepository;
    private final OrderSnapshotPersistenceService orderSnapshotPersistenceService;
    private final OrderStateMachine orderStateMachine;
    private final OrderIdempotencyService orderIdempotencyService;
    private final OrderCodeGenerator orderCodeGenerator;

    @Override
    @Transactional(readOnly = true)
    public OrderCheckoutCalculationResult calculateCheckout(OrderCheckoutCalculationRequest request) {
        CalculationPipelineContext ctx = executeCalculationPipeline(request);
        return ctx.calculationResult();
    }

    @Override
    public OrderCheckoutCommitResult commitCheckout(OrderCheckoutCommitRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("OrderCheckoutCommitRequest must not be null");
        }
        OrderCheckoutCalculationRequest calcReq = request.getCalculationRequest();
        if (calcReq == null) {
            throw new IllegalArgumentException("Calculation request inside commit request must not be null");
        }

        String merchantId = calcReq.getMerchantId();
        String idempotencyKey = request.getIdempotencyKey();

        return orderIdempotencyService.executeIdempotent(
                merchantId,
                "CHECKOUT_COMMIT",
                idempotencyKey,
                request,
                OrderCheckoutCommitResult.class,
                () -> executeCommitPipeline(request)
        );
    }

    /**
     * Executes the read-only calculation pipeline and preserves raw TaxQuoteResult for atomic commit.
     */
    private CalculationPipelineContext executeCalculationPipeline(OrderCheckoutCalculationRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("OrderCheckoutCalculationRequest must not be null");
        }

        String merchantId = request.getMerchantId();
        String storeId = request.getStoreId();

        if (merchantId == null || merchantId.isBlank()) {
            throw new IllegalArgumentException("merchantId is required for checkout calculation");
        }
        if (storeId == null || storeId.isBlank()) {
            throw new IllegalArgumentException("storeId is required for checkout calculation");
        }

        List<CheckoutLineItemRequest> lineRequests = request.getItems();
        if (lineRequests == null || lineRequests.isEmpty()) {
            throw new IllegalArgumentException("Checkout request must contain at least one line item");
        }

        // 1. Validate Store Tenant Ownership & Active Status
        boolean isStoreActive = merchantQueryApi.isStoreActive(merchantId, storeId);
        if (!isStoreActive) {
            log.error("Rejected checkout: Store '{}' is not active or does not belong to merchant '{}'", storeId, merchantId);
            throw new StoreAccessDeniedException("Cửa hàng " + storeId + " không hoạt động hoặc không thuộc quyền sở hữu của merchant " + merchantId);
        }

        // 2. Validate Products in Catalog
        Set<String> productIds = lineRequests.stream()
                .map(CheckoutLineItemRequest::getMerchantProductId)
                .collect(Collectors.toSet());

        Map<String, ProductSummaryDto> productSummaries = catalogApi().getProductSummariesByIds(productIds);
        Map<String, Boolean> storeEnabledMap = catalogApi().checkProductsEnabledAtStore(storeId, productIds);

        for (CheckoutLineItemRequest lineReq : lineRequests) {
            String pid = lineReq.getMerchantProductId();
            ProductSummaryDto summary = productSummaries.get(pid);

            if (summary == null) {
                log.error("Product '{}' not found in catalog for checkout", pid);
                throw new ResourceNotFoundException("Không tìm thấy sản phẩm trong danh mục: " + pid);
            }
            if (!Objects.equals(merchantId, summary.merchantId())) {
                log.error("Cross-tenant product access: product '{}' belongs to merchant '{}', requested by '{}'",
                        pid, summary.merchantId(), merchantId);
                throw new SecurityException("Sản phẩm " + pid + " không thuộc quyền sở hữu của merchant " + merchantId);
            }
            if (!summary.isActive()) {
                log.error("Product '{}' is INACTIVE", pid);
                throw new IllegalStateException("Sản phẩm " + pid + " hiện đang không hoạt động (INACTIVE)");
            }
            if (Boolean.FALSE.equals(storeEnabledMap.get(pid))) {
                log.error("Product '{}' is disabled at store '{}'", pid, storeId);
                throw new IllegalStateException("Sản phẩm " + pid + " đã bị vô hiệu hóa tại chi nhánh " + storeId);
            }
        }

        // 3. Resolve Pricing & Promotions via PriceCalculationApi (5-tier resolution)
        List<PriceBatchQuoteRequest.ItemQuote> batchItems = lineRequests.stream()
                .map(lr -> PriceBatchQuoteRequest.ItemQuote.builder()
                        .merchantProductId(lr.getMerchantProductId())
                        .quantity(lr.getQuantity())
                        .build())
                .toList();

        PriceBatchQuoteRequest batchPriceReq = PriceBatchQuoteRequest.builder()
                .merchantId(merchantId)
                .storeId(storeId)
                .items(batchItems)
                .build();

        PriceBatchQuoteResponse batchPriceResp = priceCalculationApi.calculateBatch(batchPriceReq);

        Map<String, PriceQuoteResponse> quotesByProduct = new HashMap<>();
        if (batchPriceResp != null && batchPriceResp.getItems() != null) {
            for (PriceQuoteResponse pqr : batchPriceResp.getItems()) {
                if (pqr.getErrorCode() != null || pqr.getBaseUnitPrice() == null) {
                    log.error("Pricing resolution failed for product '{}': {}", pqr.getMerchantProductId(), pqr.getErrorMessage());
                    throw new BusinessException(
                            "PRICE_NOT_CONFIGURED: Không tìm thấy giá bán cho sản phẩm " + pqr.getMerchantProductId() +
                                    (pqr.getErrorMessage() != null ? " (" + pqr.getErrorMessage() + ")" : ""),
                            HttpStatus.NOT_FOUND
                    );
                }
                quotesByProduct.put(pqr.getMerchantProductId(), pqr);
            }
        }

        // 4. Order-Level Proportional Discount Allocation
        BigDecimal requestedOrderDiscount = request.getOrderLevelDiscount() != null
                ? request.getOrderLevelDiscount()
                : BigDecimal.ZERO;

        if (requestedOrderDiscount.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Chiết khấu toàn đơn không thể là số âm");
        }
        // Đợt 6 (quyết định Owner Mục 7.3): chưa mở giảm giá thủ công
        // tại quầy, chỉ Promotion tự động theo dòng. Chặn tại lõi tính
        // tiền để mọi đường checkout không lách qua UI.
        if (requestedOrderDiscount.compareTo(BigDecimal.ZERO) > 0) {
            throw new BusinessException("MANUAL_DISCOUNT_NOT_SUPPORTED", HttpStatus.BAD_REQUEST);
        }

        List<DiscountableLineAdapter> discountableLines = new ArrayList<>();
        int lineIndex = 0;
        for (CheckoutLineItemRequest lr : lineRequests) {
            PriceQuoteResponse pqr = quotesByProduct.get(lr.getMerchantProductId());
            String lineId = (lr.getLineId() != null && !lr.getLineId().isBlank())
                    ? lr.getLineId()
                    : "LINE-" + (++lineIndex);

            discountableLines.add(DiscountableLineAdapter.builder()
                    .lineId(lineId)
                    .merchantProductId(lr.getMerchantProductId())
                    .quantity(lr.getQuantity())
                    .lineAmountBeforeOrderDiscount(pqr.getLineTotal())
                    .discountEligible(Boolean.TRUE.equals(lr.getDiscountEligible()))
                    .build());
        }

        DiscountAllocationResult discountResult = discountAllocationService.allocate(requestedOrderDiscount, discountableLines);
        Map<String, BigDecimal> allocatedDiscountMap = discountResult.getAllocatedLines().stream()
                .collect(Collectors.toMap(
                        com.posadvance.platform.order.internal.service.discount.AllocatedLineDiscount::getLineId,
                        com.posadvance.platform.order.internal.service.discount.AllocatedLineDiscount::getAllocatedDiscount
                ));

        // 5. Accounting Tax Core VAT Calculation
        Instant now = Instant.now();
        String policyVersion = (request.getPolicyVersion() != null && !request.getPolicyVersion().isBlank())
                ? request.getPolicyVersion()
                : "VN-VAT-2026.1";

        List<TaxQuoteLineRequest> taxQuoteLines = new ArrayList<>();
        for (DiscountableLineAdapter dla : discountableLines) {
            PriceQuoteResponse pqr = quotesByProduct.get(dla.getMerchantProductId());
            BigDecimal allocDisc = allocatedDiscountMap.getOrDefault(dla.getLineId(), BigDecimal.ZERO);
            BigDecimal netLineAmount = dla.getLineAmountBeforeOrderDiscount().subtract(allocDisc);

            CheckoutLineItemRequest origReq = lineRequests.stream()
                    .filter(r -> Objects.equals(r.getMerchantProductId(), dla.getMerchantProductId()))
                    .findFirst()
                    .orElse(null);

            taxQuoteLines.add(TaxQuoteLineRequest.builder()
                    .lineId(dla.getLineId())
                    .merchantProductId(dla.getMerchantProductId())
                    .quantity(dla.getQuantity())
                    .unitPrice(pqr.getUnitPriceAfterDiscount())
                    .lineAmount(netLineAmount)
                    .lineAmountBeforeDiscount(dla.getLineAmountBeforeOrderDiscount())
                    .allocatedDiscount(allocDisc)
                    .isTaxInclusive(origReq != null ? origReq.getIsTaxInclusive() : null)
                    .discountEligible(dla.isDiscountEligible())
                    .build());
        }

        TaxQuoteRequest taxQuoteReq = TaxQuoteRequest.builder()
                .merchantId(merchantId)
                .storeId(storeId)
                .quoteTimestamp(now)
                .taxPointAt(now)
                // Accounting resolves the method from the Merchant taxpayer profile.
                .policyVersion(policyVersion)
                .roundingPolicy(RoundingPolicy.PER_LINE)
                .orderLevelDiscountAmount(requestedOrderDiscount)
                .lines(taxQuoteLines)
                .build();

        TaxQuoteResult taxQuoteResult = taxCalculationFacade.calculateTaxQuote(taxQuoteReq);

        // 6. Build Comprehensive CheckoutLineItemResult
        Map<String, TaxQuoteLineResult> taxLineResultsById = (taxQuoteResult.getLines() != null)
                ? taxQuoteResult.getLines().stream().collect(Collectors.toMap(TaxQuoteLineResult::getLineId, Function.identity(), (a, b) -> a))
                : Collections.emptyMap();

        List<CheckoutLineItemResult> lineResults = new ArrayList<>();
        BigDecimal totalSubtotal = BigDecimal.ZERO;
        BigDecimal totalCatalogPromoDiscount = BigDecimal.ZERO;
        BigDecimal totalNetLineAmount = BigDecimal.ZERO;

        for (DiscountableLineAdapter dla : discountableLines) {
            ProductSummaryDto prod = productSummaries.get(dla.getMerchantProductId());
            PriceQuoteResponse pqr = quotesByProduct.get(dla.getMerchantProductId());
            TaxQuoteLineResult tqlr = taxLineResultsById.get(dla.getLineId());
            BigDecimal allocDisc = allocatedDiscountMap.getOrDefault(dla.getLineId(), BigDecimal.ZERO);
            BigDecimal netLineAmount = dla.getLineAmountBeforeOrderDiscount().subtract(allocDisc);

            totalSubtotal = totalSubtotal.add(pqr.getLineSubtotal());
            totalCatalogPromoDiscount = totalCatalogPromoDiscount.add(pqr.getLineDiscountTotal());
            totalNetLineAmount = totalNetLineAmount.add(netLineAmount);

            CheckoutLineItemResult lineItemRes = CheckoutLineItemResult.builder()
                    .lineId(dla.getLineId())
                    .merchantProductId(dla.getMerchantProductId())
                    .productName(prod.name())
                    .sku(prod.sku())
                    .baseUnit(prod.unitCode())
                    .quantity(dla.getQuantity())
                    .baseUnitPrice(pqr.getBaseUnitPrice())
                    .priceSource(pqr.getPriceSource())
                    .priceVersion(pqr.getPriceVersion())
                    .sourcePriceId(pqr.getSourcePriceId())
                    .promotionName(pqr.getPromotion() != null ? pqr.getPromotion().getName() : null)
                    .unitPriceAfterDiscount(pqr.getUnitPriceAfterDiscount())
                    .lineSubtotal(pqr.getLineSubtotal())
                    .linePromotionDiscount(pqr.getLineDiscountTotal())
                    .lineAmountBeforeOrderDiscount(dla.getLineAmountBeforeOrderDiscount())
                    .discountEligible(dla.isDiscountEligible())
                    .allocatedOrderDiscount(allocDisc)
                    .netLineAmount(netLineAmount)
                    .taxCategory(tqlr != null ? tqlr.getTaxCategory() : null)
                    .taxRateCode(tqlr != null ? tqlr.getTaxRateCode() : null)
                    .vatRate(tqlr != null ? tqlr.getVatRate() : null)
                    .taxableBase(tqlr != null ? tqlr.getTaxableBase() : null)
                    .vatAmount(tqlr != null ? tqlr.getVatAmount() : null)
                    .nonTaxableAmount(tqlr != null ? tqlr.getNonTaxableAmount() : null)
                    .outsideScopeAmount(tqlr != null ? tqlr.getOutsideScopeAmount() : null)
                    .isTaxInclusive(tqlr != null ? tqlr.getIsTaxInclusive() : null)
                    .linePayable(tqlr != null ? tqlr.getLinePayable() : netLineAmount)
                    .taxRuleId(tqlr != null ? tqlr.getRuleId() : null)
                    .taxRuleVersion(tqlr != null ? tqlr.getRuleVersion() : null)
                    .legalReference(tqlr != null ? tqlr.getLegalReference() : null)
                    .legalProvisionRefs(tqlr != null ? tqlr.getLegalProvisionRefs() : Collections.emptyList())
                    .roundingEvidence(tqlr != null ? tqlr.getRoundingEvidence() : null)
                    .build();

            lineResults.add(lineItemRes);
        }

        OrderCheckoutCalculationResult calcResult = OrderCheckoutCalculationResult.builder()
                .merchantId(merchantId)
                .storeId(storeId)
                .customerId(request.getCustomerId())
                .totalSubtotal(totalSubtotal)
                .totalCatalogPromotionDiscount(totalCatalogPromoDiscount)
                .totalOrderDiscount(requestedOrderDiscount)
                .totalNetLineAmount(totalNetLineAmount)
                .totalTaxableBase(taxQuoteResult.getTotalTaxableBase())
                .totalVatAmount(taxQuoteResult.getTotalVatAmount())
                .totalNonTaxableAmount(taxQuoteResult.getTotalNonTaxableAmount())
                .totalOutsideScopeAmount(taxQuoteResult.getTotalOutsideScopeAmount())
                .totalPayableAmount(taxQuoteResult.getTotalPayableAmount())
                .roundingDifference(taxQuoteResult.getRoundingDifference())
                .taxQuoteId(taxQuoteResult.getQuoteId())
                .taxCalculationStatus(taxQuoteResult.getCalculationStatus())
                .taxPolicyVersion(taxQuoteResult.getPolicyVersion())
                .taxpayerProfileVersion(taxQuoteResult.getTaxpayerProfileVersion())
                .taxCalculationMethod(taxQuoteResult.getCalculationMethod())
                .quoteAt(taxQuoteResult.getQuoteAt())
                .taxPointAt(taxQuoteResult.getTaxPointAt())
                .lines(lineResults)
                .taxBreakdowns(taxQuoteResult.getTaxBreakdowns())
                .auditEvidence(taxQuoteResult.getRoundingEvidence())
                .build();

        return new CalculationPipelineContext(calcResult, taxQuoteResult);
    }

    /**
     * Executes atomic database persistence for the calculated order.
     */
    @Transactional
    public OrderCheckoutCommitResult executeCommitPipeline(OrderCheckoutCommitRequest request) {
        CalculationPipelineContext ctx = executeCalculationPipeline(request.getCalculationRequest());
        OrderCheckoutCalculationResult calc = ctx.calculationResult();
        TaxQuoteResult taxQuote = ctx.taxQuoteResult();

        // 1. Generate Order Code
        String orderCode = orderCodeGenerator.nextOrderCode();

        // 2. Build Order Entity in DRAFT status
        Order order = Order.builder()
                .merchantId(calc.getMerchantId())
                .storeId(calc.getStoreId())
                .customerId(calc.getCustomerId())
                .cashierKeycloakUserId(com.posadvance.platform.common.security.SecurityUtils.getCurrentKeycloakUserId())
                .orderCode(orderCode)
                .status(OrderStatus.DRAFT)
                .totalAmount(calc.getTotalPayableAmount())
                .totalOrderDiscount(calc.getTotalOrderDiscount())
                .paymentMethod(request.getPaymentMethod())
                .build();

        // 3. Build & Attach OrderItem Entities
        for (CheckoutLineItemResult line : calc.getLines()) {
            OrderItem item = OrderItem.builder()
                    .order(order)
                    .itemType(OrderItemType.CATALOG)
                    .merchantProductId(line.getMerchantProductId())
                    .identityResolutionStatus("VERIFIED_CATALOG_MAPPING")
                    .sku(line.getSku())
                    .productName(line.getProductName())
                    .baseUnit(line.getBaseUnit())
                    .quantity(line.getQuantity())
                    .unitPrice(line.getUnitPriceAfterDiscount())
                    .lineTotal(line.getLinePayable())
                    .allocatedOrderDiscount(line.getAllocatedOrderDiscount())
                    .build();

            order.addItem(item);
        }

        // 4. Save Initial Order (DRAFT)
        Order savedOrder = orderRepository.save(order);

        // 5. Attach Immutable Tax Quote Snapshot
        Order orderWithSnapshot = orderSnapshotPersistenceService.persistTaxSnapshot(savedOrder, taxQuote);

        // 6. Transition DRAFT -> PENDING_PAYMENT via OrderStateMachine
        OrderStateMachine.TransitionContext transitionContext = OrderStateMachine.TransitionContext.builder()
                .tenantMerchantId(orderWithSnapshot.getMerchantId())
                .actorId(request.getActorId())
                .actorRole(request.getActorRole() != null ? request.getActorRole() : "CASHIER")
                .build();

        Order transitionedOrder = orderStateMachine.transition(
                orderWithSnapshot.getId(),
                OrderStatus.PENDING_PAYMENT,
                transitionContext
        );

        log.info("Successfully committed checkout order {} (code={}) in PENDING_PAYMENT status for merchant={}",
                transitionedOrder.getId(), transitionedOrder.getOrderCode(), transitionedOrder.getMerchantId());

        return OrderCheckoutCommitResult.builder()
                .orderId(transitionedOrder.getId())
                .orderCode(transitionedOrder.getOrderCode())
                .merchantId(transitionedOrder.getMerchantId())
                .storeId(transitionedOrder.getStoreId())
                .customerId(transitionedOrder.getCustomerId())
                .status(transitionedOrder.getStatus())
                .paymentMethod(transitionedOrder.getPaymentMethod())
                .totalAmount(transitionedOrder.getTotalAmount())
                .totalTaxableBase(transitionedOrder.getTotalTaxableBase())
                .totalVatAmount(transitionedOrder.getTotalVatAmount())
                .totalNonTaxableAmount(transitionedOrder.getTotalNonTaxableAmount())
                .totalOutsideScopeAmount(transitionedOrder.getTotalOutsideScopeAmount())
                .totalOrderDiscount(transitionedOrder.getTotalOrderDiscount())
                .priceIncludesTax(transitionedOrder.getPriceIncludesTax())
                .taxQuoteId(taxQuote.getQuoteId())
                .taxPolicyVersion(transitionedOrder.getTaxPolicyVersion())
                .taxpayerProfileVersion(transitionedOrder.getTaxpayerProfileVersion())
                .taxCalculationStatus(transitionedOrder.getTaxCalculationStatus())
                .snapshotVersion(transitionedOrder.getSnapshotVersion())
                .items(calc.getLines())
                .orderVersion(transitionedOrder.getVersion())
                .createdAt(transitionedOrder.getCreatedAt())
                .idempotentReplay(false)
                .build();
    }

    private record CalculationPipelineContext(
            OrderCheckoutCalculationResult calculationResult,
            TaxQuoteResult taxQuoteResult
    ) {}

    @Getter
    @Builder
    private static class DiscountableLineAdapter implements DiscountableLine {
        private final String lineId;
        private final String merchantProductId;
        private final BigDecimal quantity;
        private final BigDecimal lineAmountBeforeOrderDiscount;
        private final boolean discountEligible;
        private final TaxCategory taxCategory;
    }
}
