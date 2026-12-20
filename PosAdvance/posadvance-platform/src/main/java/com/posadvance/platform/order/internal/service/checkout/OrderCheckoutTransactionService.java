package com.posadvance.platform.order.internal.service.checkout;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.finance.api.FinanceApi;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.accounting.api.tax.TaxResolutionException;
import com.posadvance.platform.catalog.api.CatalogApi;
import com.posadvance.platform.catalog.api.dto.PriceQuoteRequest;
import com.posadvance.platform.catalog.api.dto.PriceQuoteResponse;
import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.catalog.api.price.PriceCalculationApi;
import com.posadvance.platform.inventory.api.InventoryReservationApi;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductItemRequest;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductRequest;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductResponse;
import com.posadvance.platform.inventory.api.dto.PosSaleItemCostSnapshot;
import com.posadvance.platform.inventory.api.dto.PosSaleRevertRequest;
import com.posadvance.platform.order.api.cart.CartContracts;
import com.posadvance.platform.order.internal.dto.request.CreateOrderItemRequest;
import com.posadvance.platform.order.internal.dto.request.CreateOrderRequest;
import com.posadvance.platform.order.internal.entity.Order;
import com.posadvance.platform.order.internal.entity.OrderItem;
import com.posadvance.platform.order.internal.enums.OrderStatus;
import com.posadvance.platform.order.internal.enums.PaymentMethod;
import com.posadvance.platform.order.internal.exception.PriceNotAvailableException;
import com.posadvance.platform.order.internal.exception.ProductNotAvailableException;
import com.posadvance.platform.order.internal.exception.StockInsufficientException;
import com.posadvance.platform.order.internal.repository.OrderIdempotencyRepository;
import com.posadvance.platform.order.internal.repository.OrderRepository;
import com.posadvance.platform.order.internal.util.OrderCodeGenerator;

import jakarta.annotation.Nullable;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@Service
public class OrderCheckoutTransactionService {
    @org.springframework.beans.factory.annotation.Autowired
    private com.posadvance.platform.finance.api.shift.OperationalShiftGate operationalShifts;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.posadvance.platform.product.api.UnitOfMeasureApi unitOfMeasureApi;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.posadvance.platform.product.api.StoreSellingPolicyApi storeSellingPolicy;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.posadvance.platform.finance.api.CustomerDebtApi customerDebt;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.posadvance.platform.accounting.api.SalesPostingApi salesPosting;


    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager cartEntityManager;
    @org.springframework.beans.factory.annotation.Value("${inventory.reservation.checkout-admission-enabled:false}")
    private boolean reservationAdmission;
    private com.posadvance.platform.inventory.api.InventoryHoldApi holds;
    private org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.price.api.PromotionClaimApi> promotionClaimsProvider;
    @org.springframework.beans.factory.annotation.Autowired
    public void promotionClaimContract(org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.price.api.PromotionClaimApi> claims){this.promotionClaimsProvider=claims;}

    /** Claim khuyến mãi là bắt buộc khi quote có promotion: thiếu bean thì 503, không bán với giảm giá chưa chốt ngân sách. */
    private com.posadvance.platform.price.api.PromotionClaimApi promotionClaims() {
        var provider = promotionClaimsProvider == null ? null : promotionClaimsProvider.getIfUnique();
        if (provider == null) throw new BusinessException("PROMOTION_CLAIM_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        return provider;
    }
    private org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.price.api.PromotionEvaluationApi> promotionEvaluationProvider;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void promotionEvaluationContract(org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.price.api.PromotionEvaluationApi> evaluation){this.promotionEvaluationProvider=evaluation;}

    /** Engine khuyến mãi Multi-UOM cho đơn vị bán phụ; Spring luôn có bean, fixture dựng tay không setter giữ hành vi cũ. */
    private com.posadvance.platform.price.api.PromotionEvaluationApi promotionEvaluation() {
        return promotionEvaluationProvider == null ? null : promotionEvaluationProvider.getIfUnique();
    }
    private org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductConfigurationApi> configurationsProvider;

    @org.springframework.beans.factory.annotation.Autowired
    public void reservationContracts(com.posadvance.platform.inventory.api.InventoryHoldApi holds,
            org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductConfigurationApi> configurations) {
        this.holds = holds;
        this.configurationsProvider = configurations;
    }

    private final OrderRepository orderRepository;
    private final PriceCalculationApi priceCalculationApi;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.catalog.api.CatalogApi> catalogApiProvider;

    /**
     * Lấy bean CatalogApi thật do module sở hữu cung cấp.
     *
     * <p>
     * BLOCKED_DECISION: contract này chưa có implementation đã chốt nguồn
     * dữ liệu/tenant scope, nên consumer chỉ giữ ObjectProvider để Spring
     * context khởi động được. Thiếu bean (hoặc có nhiều bean) thì dừng ngay
     * tại điểm dùng với lỗi 503 CATALOG_PROVIDER_UNAVAILABLE: không trả dữ liệu
     * giả, không bỏ qua
     * kiểm tra tenant/permission và không để NullPointerException che lỗi.
     * Khi module sở hữu có implementation thật, helper này tự nhận bean đó.
     * </p>
     */
    private com.posadvance.platform.catalog.api.CatalogApi catalogApi() {
        com.posadvance.platform.catalog.api.CatalogApi provider = catalogApiProvider == null ? null
                : catalogApiProvider.getIfUnique();
        if (provider == null) {
            throw new BusinessException("CATALOG_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return provider;
    }

    /**
     * Lấy bean ProductConfigurationApi thật do module sở hữu cung cấp.
     *
     * <p>
     * BLOCKED_DECISION: contract này chưa có implementation đã chốt nguồn
     * dữ liệu/tenant scope, nên consumer chỉ giữ ObjectProvider để Spring
     * context khởi động được. Thiếu bean (hoặc có nhiều bean) thì dừng ngay
     * tại điểm dùng với lỗi 503 PRODUCT_CONFIGURATION_PROVIDER_UNAVAILABLE: không
     * trả dữ liệu giả, không bỏ qua
     * kiểm tra tenant/permission và không để NullPointerException che lỗi.
     * Khi module sở hữu có implementation thật, helper này tự nhận bean đó.
     * </p>
     */
    private com.posadvance.platform.product.api.ProductConfigurationApi configurations() {
        com.posadvance.platform.product.api.ProductConfigurationApi provider = configurationsProvider == null ? null
                : configurationsProvider.getIfUnique();
        if (provider == null) {
            throw new BusinessException("PRODUCT_CONFIGURATION_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return provider;
    }

    private final InventoryReservationApi inventoryReservationApi;
    private final OrderCodeGenerator orderCodeGenerator;
    private final ObjectMapper objectMapper;
    private final OrderIdempotencyRepository idempotencyRepository;
    private final com.posadvance.platform.finance.api.FinanceApi financeApi;
    private final com.posadvance.platform.accounting.api.tax.TaxCheckoutExecution taxCheckout;
    private final com.posadvance.platform.order.internal.repository.OrderLotAllocationRepository orderLotAllocationRepository;

    @org.springframework.beans.factory.annotation.Autowired
    public OrderCheckoutTransactionService(
            OrderRepository orderRepository,
            PriceCalculationApi priceCalculationApi,
            org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.catalog.api.CatalogApi> catalogApi,
            InventoryReservationApi inventoryReservationApi,
            OrderCodeGenerator orderCodeGenerator,
            ObjectMapper objectMapper,
            @org.springframework.lang.Nullable OrderIdempotencyRepository idempotencyRepository,
            com.posadvance.platform.finance.api.FinanceApi financeApi,
            com.posadvance.platform.accounting.api.tax.TaxCheckoutExecution taxCheckout,
            @org.springframework.lang.Nullable com.posadvance.platform.order.internal.repository.OrderLotAllocationRepository orderLotAllocationRepository) {
        this.orderRepository = orderRepository;
        this.priceCalculationApi = priceCalculationApi;
        this.catalogApiProvider = catalogApi;
        this.inventoryReservationApi = inventoryReservationApi;
        this.orderCodeGenerator = orderCodeGenerator;
        this.objectMapper = objectMapper;
        this.idempotencyRepository = idempotencyRepository;
        this.financeApi = financeApi;
        this.taxCheckout = taxCheckout;
        this.orderLotAllocationRepository = orderLotAllocationRepository;
    }

    public OrderCheckoutTransactionService(
            OrderRepository orderRepository,
            PriceCalculationApi priceCalculationApi,
            ObjectProvider<CatalogApi> catalogApi,
            InventoryReservationApi inventoryReservationApi,
            OrderCodeGenerator orderCodeGenerator,
            ObjectMapper objectMapper,
            @Nullable OrderIdempotencyRepository idempotencyRepository,
            FinanceApi financeApi,
            com.posadvance.platform.accounting.api.tax.TaxCheckoutExecution taxCheckout) {
        this(orderRepository, priceCalculationApi, catalogApi, inventoryReservationApi, orderCodeGenerator,
                objectMapper, idempotencyRepository, financeApi, taxCheckout, null);
    }

    // Compatibility for existing legacy-only fixtures. A tax reference still fails
    // closed without the adapter.
    public OrderCheckoutTransactionService(OrderRepository orders, PriceCalculationApi pricing,
            ObjectProvider<CatalogApi> catalog,
            InventoryReservationApi inventory, OrderCodeGenerator codes, ObjectMapper mapper,
            OrderIdempotencyRepository keys,
            FinanceApi finance) {
        this(orders, pricing, catalog, inventory, codes, mapper, keys, finance, null, null);
    }

    public OrderCheckoutTransactionService(OrderRepository orders, PriceCalculationApi pricing,
            ObjectProvider<CatalogApi> catalog,
            InventoryReservationApi inventory, OrderCodeGenerator codes, ObjectMapper mapper,
            OrderIdempotencyRepository keys) {
        this(orders, pricing, catalog, inventory, codes, mapper, keys, null, null, null);
    }

    public OrderCheckoutTransactionService(
            OrderRepository orderRepository,
            PriceCalculationApi priceCalculationApi,
            ObjectProvider<CatalogApi> catalogApi,
            InventoryReservationApi inventoryReservationApi,
            OrderCodeGenerator orderCodeGenerator,
            ObjectMapper objectMapper) {
        this(orderRepository, priceCalculationApi, catalogApi, inventoryReservationApi, orderCodeGenerator,
                objectMapper, null, null, null, null);
    }

    /**
     * Executes atomic local order preparation and stock deduction in a single ACID
     * transaction.
     * Guaranteed to run through Spring AOP CGLIB proxy when injected into
     * OrderServiceImpl.
     */
    @Transactional(propagation = Propagation.REQUIRED, rollbackFor = Exception.class)
    public Order prepareAndCommitLocalOrder(CreateOrderRequest request, String merchantId, String storeId) {
        return prepareAndCommitLocalOrder(request, merchantId, storeId, null, null);
    }

    @Transactional(propagation = Propagation.REQUIRED, rollbackFor = Exception.class)
    public Order prepareAndCommitLocalOrder(
            CreateOrderRequest request, String merchantId, String storeId, String idempotencyKey, String claimToken) {
        return prepareLocal(request, merchantId, storeId, idempotencyKey, claimToken, null);
    }

    /**
     * Server-only Cart carrier, minted under real Cart locks. No client quote /
     * remote provider in this path.
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public Order prepareFrozenCashOrder(com.posadvance.platform.order.internal.cart.PreparedCartCheckout source) {
        if (source == null || cartEntityManager == null)
            throw new IllegalStateException("CART_CHECKOUT_SOURCE_REQUIRED");
        var evidence = source.requireLocked(cartEntityManager);
        if (evidence.lines().isEmpty() || evidence.lines().size() > 100 || !"VND".equals(evidence.currencyCode())
                || evidence.lines().stream()
                        .map(CartContracts.PreparedLine::lineId).distinct()
                        .count() != evidence.lines().size())
            throw new IllegalStateException("CART_CHECKOUT_EVIDENCE_INVALID");
        return prepareLocal(source.request(), source.merchantId(), source.storeId(), null, null, evidence);
    }

    private Order prepareLocal(CreateOrderRequest request, String merchantId, String storeId, String idempotencyKey,
            String claimToken,
            CartContracts.Preparation frozen) {
        if (operationalShifts != null) operationalShifts.fence(merchantId, storeId);
        if (taxCheckout != null) {
            taxCheckout.requireLegacyCheckout(merchantId, storeId, request.getTaxCheckout());
        } else if (request.getTaxCheckout() != null) {
            throw new TaxResolutionException(
                    "TAX_CHECKOUT_DISABLED", "Tax execution adapter is required");
        }
        if (request.getItems().stream().anyMatch(item -> item.getTaxLineId() != null)) {
            // No quote-bound lines may silently enter the legacy flow, even without a quote
            // header.
            throw new com.posadvance.platform.accounting.api.tax.TaxResolutionException(
                    "TAX_CHECKOUT_DISABLED", "Tax quote line references require verified tax execution");
        }
        boolean reservation = frozen != null && reservationAdmission;
        if (reservation && (!"CASH".equalsIgnoreCase(request.getPaymentMethod()) || holds == null
                || configurationsProvider == null || configurationsProvider.getIfUnique() == null))
            throw new IllegalStateException("RESERVATION_CHECKOUT_CONTRACT_REQUIRED");
        var pinned = new TreeMap<String, com.posadvance.platform.product.api.ProductConfigurationApi.Snapshot>();
        if (frozen != null)
            for (var line : frozen.lines().stream()
                    .sorted(Comparator
                            .comparing(com.posadvance.platform.order.api.cart.CartContracts.PreparedLine::productId))
                    .toList())
                pinned.put(line.lineId().toString(),
                        configurations().requirePinned(merchantId, storeId, line.productId(), line.configurationId()));
        UUID orderId = UUID.randomUUID();
        String orderCode = orderCodeGenerator.nextOrderCode();
        PaymentMethod paymentMethod = PaymentMethod.valueOf(request.getPaymentMethod().toUpperCase());

        if (paymentMethod == PaymentMethod.DEBT && (request.getCustomerId() == null || request.getCustomerId().isBlank()))
            throw new IllegalArgumentException("Ghi nợ yêu cầu khách hàng");
        OrderStatus initialStatus = (paymentMethod == PaymentMethod.CASH
                || paymentMethod == PaymentMethod.MANUAL_TRANSFER
                || paymentMethod == PaymentMethod.DEBT)
                        ? OrderStatus.AWAITING_PAYMENT
                        : OrderStatus.PENDING;

        List<PosSaleDeductItemRequest> deductItems = new ArrayList<>();
        // Tổng giảm giá theo từng promotion từ quote phía server, để claim ngân sách nguyên tử (DEC-08).
        Map<String, BigDecimal> promotionDiscounts = new TreeMap<>();
        List<OrderItem> preparedOrderItems = new ArrayList<>();
        BigDecimal totalAmount = BigDecimal.ZERO;
        String currencyCode = null;
        boolean allCurrenciesKnown = true;

        for (CreateOrderItemRequest itemReq : request.getItems()) {
            UUID lineId = frozen == null ? UUID.randomUUID() : frozen.lines().get(preparedOrderItems.size()).lineId();
            String variantId = itemReq.getVariantId();
            BigDecimal quantity = itemReq.getQuantity();

            if (quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Số lượng sản phẩm không hợp lệ: " + quantity);
            }

            // 1. Strict Product Ownership and Active Status Validation
            ProductSummaryDto summary = catalogApi().getProductSummary(merchantId, variantId).orElse(null);
            if (summary == null) {
                summary = catalogApi().getProductSummaryById(variantId).orElse(null);
                if (summary == null) {
                    throw new ProductNotAvailableException("Không tìm thấy sản phẩm trong hệ thống: " + variantId);
                }
                if (!merchantId.equals(summary.merchantId())) {
                    throw new ProductNotAvailableException(
                            "Sản phẩm " + variantId + " không thuộc sở hữu của Merchant " + merchantId);
                }
            }

            if (!summary.isActive()) {
                throw new ProductNotAvailableException(
                        "Sản phẩm " + variantId + " đã bị vô hiệu hóa hoặc ngừng kinh doanh");
            }

            // 2a. Store Selling Policy: tắt bán tường minh tại Store thì chặn checkout.
            // Bean cùng deployment: thiếu bean là lỗi cấu hình, fail-closed 503
            // thay vì bán qua chính sách đã tắt (như promotion claim provider).
            if (storeSellingPolicy == null)
                throw new BusinessException("STORE_SELLING_POLICY_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
            if (!storeSellingPolicy.isSellingEnabled(
                    UUID.fromString(merchantId), UUID.fromString(storeId), UUID.fromString(variantId))) {
                throw new ProductNotAvailableException(
                        "Sản phẩm " + variantId + " đang tắt bán tại chi nhánh " + storeId);
            }

            // 2. Strict Store Visibility Validation
            Map<String, Boolean> enabledMap = catalogApi().checkProductsEnabledAtStore(storeId,
                    Collections.singletonList(variantId));
            if (enabledMap != null && Boolean.FALSE.equals(enabledMap.get(variantId))) {
                throw new ProductNotAvailableException(
                        "Sản phẩm " + variantId + " không được kích hoạt tại chi nhánh " + storeId);
            }

            var config = frozen == null ? null : pinned.get(lineId.toString());
            if (frozen != null && config == null) {
                throw new IllegalStateException("PRODUCT_CONFIGURATION_EVIDENCE_REQUIRED");
            }
            String productKind = requireProductKind(config == null ? summary.productKind() : config.productKind());
            String baseUnit = (summary.unitCode() != null) ? summary.unitCode() : "Cái";

            // 2b. Phân giải đơn vị bán & quy đổi sang đơn vị cơ sở từ Backend (CP-02, không tin factor client).
            com.posadvance.platform.product.api.UnitOfMeasureApi.CheckoutUnitResolution unitResolution = null;
            if (unitOfMeasureApi != null) {
                unitResolution = unitOfMeasureApi.resolveForCheckout(
                        merchantId, storeId, variantId, baseUnit, itemReq.getSellingUnitCode(), quantity);
            } else if (itemReq.getSellingUnitCode() != null && !itemReq.getSellingUnitCode().isBlank()
                    && !itemReq.getSellingUnitCode().trim().equalsIgnoreCase(baseUnit)) {
                throw new BusinessException("UNIT_CONVERSION_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
            }

            String sellingUnit = unitResolution != null ? unitResolution.sellingUnitCode() : baseUnit;
            BigDecimal conversionFactor = unitResolution != null ? unitResolution.conversionFactor() : BigDecimal.ONE;
            BigDecimal baseQuantity = unitResolution != null ? unitResolution.baseQuantity() : quantity;

            // 3. Strict Server-Side Pricing (No silent 0 VND or catalog fallback)
            BigDecimal unitPrice;
            BigDecimal lineTotal;
            BigDecimal snapshotBaseUnitPrice = null;
            BigDecimal snapshotLineDiscount = null;
            String snapshotPromotionJson = null;
            // Snapshot khuyến mãi Đợt 5 (V5_147) theo dòng: đơn vị áp
            // dụng, giảm danh nghĩa/thực áp cả dòng, cờ trần 50%/tập trung.
            String snapshotPromotionUnitCode = null;
            BigDecimal snapshotPromotionNominal = null;
            BigDecimal snapshotPromotionApplied = null;
            Boolean snapshotPromotionCapped = null;
            Boolean snapshotPromotionConcentrated = null;
            if (unitResolution != null && !unitResolution.isBaseUnit()) {
                // Đơn vị quy cách khác đơn vị cơ sở dùng giá tường minh đã xác minh (không tự nhân giá cơ sở).
                unitPrice = unitResolution.explicitSellingUnitPrice();
                // Giá 0 đã cấu hình (hàng tặng/miễn phí) bán được;
                // chỉ thiếu giá/giá âm mới fail-closed (Đợt 4).
                if (unitPrice == null || unitPrice.compareTo(BigDecimal.ZERO) < 0) {
                    throw new PriceNotAvailableException("PRICE_NOT_CONFIGURED");
                }
                String explicitCurr = unitResolution.explicitCurrencyCode() != null
                        ? unitResolution.explicitCurrencyCode() : "VND";
                if (currencyCode != null && !currencyCode.equals(explicitCurr)) {
                    throw new IllegalArgumentException("Checkout requires a single verified currency");
                }
                currencyCode = explicitCurr;
                // Đợt 5 Commit 2a: đơn vị bán phụ (vd Thùng) đánh giá
                // khuyến mãi đúng đơn vị quét trên giá hiệu lực tường
                // minh của chính đơn vị đó; khuyến mãi Lon không áp
                // Thùng và ngược lại. Frozen/snapshot giữ nguyên sau chốt.
                snapshotBaseUnitPrice = unitPrice;
                snapshotLineDiscount = BigDecimal.ZERO;
                var evaluationApi = promotionEvaluation();
                // Frozen giữ snapshot đã chốt, không đánh giá lại chương
                // trình sống khi giá/chương trình đổi sau freeze.
                if (evaluationApi != null && frozen == null) {
                    var evaluated = evaluationApi.evaluateBatch(merchantId, storeId,
                            List.of(new com.posadvance.platform.price.api.PromotionEvaluationApi.PricedLineKey(
                                    lineId.toString(), variantId, sellingUnit, unitPrice, quantity)),
                            java.time.Instant.now()).get(lineId.toString());
                    if (evaluated != null) {
                        snapshotLineDiscount = evaluated.estimatedLineDiscount();
                        snapshotPromotionUnitCode = evaluated.unitCode();
                        snapshotPromotionNominal = evaluated.nominalDiscount().multiply(quantity)
                                .setScale(2, java.math.RoundingMode.HALF_UP);
                        snapshotPromotionApplied = snapshotLineDiscount;
                        snapshotPromotionCapped = evaluated.cappedByLegalLimit();
                        snapshotPromotionConcentrated = evaluated.concentratedProgram();
                        promotionDiscounts.merge(evaluated.promotionId(),
                                snapshotLineDiscount, BigDecimal::add);
                        try {
                            snapshotPromotionJson = objectMapper.writeValueAsString(List.of(
                                    PriceQuoteResponse.PromotionDetails.builder()
                                            .promotionId(evaluated.promotionId())
                                            .promotionVersion(evaluated.promotionVersion())
                                            .promotionItemId(evaluated.promotionItemId())
                                            .name(evaluated.promotionName())
                                            .pricingMethod(evaluated.pricingMethod())
                                            .value(evaluated.value())
                                            .minQuantity(evaluated.minQuantity())
                                            .unitPriceBefore(evaluated.effectivePrice())
                                            .unitPriceAfter(evaluated.unitPriceAfterDiscount())
                                            .unitCode(evaluated.unitCode())
                                            .nominalDiscount(evaluated.nominalDiscount())
                                            .appliedDiscount(evaluated.appliedDiscount())
                                            .cappedByLegalLimit(evaluated.cappedByLegalLimit())
                                            .concentratedProgram(evaluated.concentratedProgram())
                                            .applied(true).reason("APPLIED").build()));
                        } catch (Exception e) {
                            throw new IllegalStateException("PROMOTION_SNAPSHOT_SERIALIZE_FAILED", e);
                        }
                        unitPrice = evaluated.unitPriceAfterDiscount();
                    }
                }
                lineTotal = unitPrice.multiply(quantity);
                totalAmount = totalAmount.add(lineTotal);
            } else {
                PriceQuoteResponse quote;
                try {
                    quote = frozen == null ? priceCalculationApi.calculatePrice(PriceQuoteRequest.builder()
                                    .merchantId(merchantId).storeId(storeId).merchantProductId(variantId)
                                    .quantity(quantity).build())
                            : objectMapper.readValue(frozen.lines().get(preparedOrderItems.size()).quoteJson(),
                                    PriceQuoteResponse.class);
                } catch (Exception e) {
                    log.error("Lỗi khi tính giá qua PriceCalculationApi cho variant {}: {}", variantId, e.getMessage());
                    throw new PriceNotAvailableException(
                            "Lỗi dịch vụ tính giá sản phẩm " + variantId + ": " + e.getMessage());
                }

                if (quote == null || quote.getErrorCode() != null) {
                    String err = (quote != null && quote.getErrorMessage() != null) ? quote.getErrorMessage()
                            : "Không tìm thấy bảng giá hợp lệ";
                    throw new PriceNotAvailableException(
                            "Sản phẩm " + variantId + " chưa có giá bán tại chi nhánh: " + err);
                }

                if (frozen != null && (!merchantId.equals(quote.getMerchantId()) || !storeId.equals(quote.getStoreId())
                        || !variantId.equals(quote.getMerchantProductId()) || quote.getQuantity() == null
                        || quantity.compareTo(quote.getQuantity()) != 0
                        || quote.getLineTotal() == null || !"VND".equals(quote.getCurrencyCode())))
                    throw new IllegalStateException("CART_CHECKOUT_QUOTE_MISMATCH");

                unitPrice = quote.getUnitPriceAfterDiscount() != null
                        ? quote.getUnitPriceAfterDiscount()
                        : quote.getBaseUnitPrice();

                if (unitPrice == null || unitPrice.compareTo(BigDecimal.ZERO) < 0) {
                    throw new PriceNotAvailableException("Giá bán sản phẩm " + variantId + " không hợp lệ");
                }

                if (quote.getCurrencyCode() == null)
                    allCurrenciesKnown = false;
                else {
                    if (!quote.getCurrencyCode().matches("[A-Z]{3}")
                            || (currencyCode != null && !currencyCode.equals(quote.getCurrencyCode())))
                        throw new IllegalArgumentException("Checkout requires a single verified currency");
                    currencyCode = quote.getCurrencyCode();
                }
                lineTotal = frozen == null ? unitPrice.multiply(quantity) : quote.getLineTotal();
                totalAmount = totalAmount.add(lineTotal);
                collectPromotionDiscounts(quote, quantity, promotionDiscounts);
                // Snapshot bằng chứng giá/khuyến mãi từ quote server lên dòng đơn.
                snapshotBaseUnitPrice = quote.getBaseUnitPrice();
                snapshotLineDiscount = quote.getLineDiscountTotal() != null
                        ? quote.getLineDiscountTotal() : BigDecimal.ZERO;
                if (quote.getAppliedPromotions() != null && !quote.getAppliedPromotions().isEmpty()) {
                    try {
                        snapshotPromotionJson = objectMapper.writeValueAsString(quote.getAppliedPromotions());
                    } catch (Exception e) {
                        throw new IllegalStateException("PROMOTION_SNAPSHOT_SERIALIZE_FAILED", e);
                    }
                }
                // Snapshot V5_147 từ bằng chứng quote/frozen: không giải
                // lại chương trình sống nên giá/chương trình đổi sau
                // freeze/thanh toán không sửa snapshot đã chốt.
                if (quote.getAppliedPromotions() != null && !quote.getAppliedPromotions().isEmpty()) {
                    var detail = quote.getAppliedPromotions().get(0);
                    snapshotPromotionUnitCode = detail.getUnitCode() != null
                            ? detail.getUnitCode() : quote.getUnitCode();
                    snapshotPromotionNominal = detail.getNominalDiscount() == null ? null
                            : detail.getNominalDiscount().multiply(quantity)
                                    .setScale(2, java.math.RoundingMode.HALF_UP);
                    snapshotPromotionApplied = snapshotLineDiscount;
                    snapshotPromotionCapped = detail.getCappedByLegalLimit();
                    snapshotPromotionConcentrated = detail.getConcentratedProgram();
                }
            }

            String sku = (summary.sku() != null) ? summary.sku() : variantId;
            String productName = (summary.name() != null) ? summary.name() : "Sản phẩm " + variantId;

            OrderItem orderItem = OrderItem.builder()
                    .id(lineId)
                    .merchantProductId(variantId)
                    .sku(sku)
                    .productName(productName)
                    .baseUnit(baseUnit)
                    .sellingUnit(sellingUnit)
                    .sellingQuantity(quantity)
                    .conversionFactor(conversionFactor)
                    .baseQuantity(baseQuantity)
                    .unitConversionId(unitResolution != null ? unitResolution.conversionId() : null)
                    .unitConversionVersion(unitResolution != null ? unitResolution.conversionVersion() : null)
                    .productKind(productKind)
                    .quantity(quantity)
                    .unitPrice(unitPrice)
                    .baseUnitPrice(snapshotBaseUnitPrice)
                    .lineDiscountTotal(snapshotLineDiscount)
                    .promotionSnapshot(snapshotPromotionJson)
                    .promotionUnitCode(snapshotPromotionUnitCode)
                    .promotionNominalDiscount(snapshotPromotionNominal)
                    .promotionAppliedDiscount(snapshotPromotionApplied)
                    .promotionCappedByLegalLimit(snapshotPromotionCapped)
                    .promotionConcentratedProgram(snapshotPromotionConcentrated)
                    .lineTotal(lineTotal)
                    .batchDeductionMetadata("[]")
                    .build();

            if (config != null) {
                orderItem.setBaseUnit(config.unitCode());
                orderItem.setConfigurationId(config.id());
                orderItem.setInventoryTrackingMode(config.trackingMode().name());
                orderItem.setCostEvidenceStatus(config
                        .trackingMode() == com.posadvance.platform.product.api.enums.InventoryTrackingMode.UNTRACKED
                                ? "UNTRACKED_COST_CONTRACT_REQUIRED"
                                : "PENDING_PHYSICAL_COMMIT");
            }
            preparedOrderItems.add(orderItem);

            // Inventory luôn khấu trừ theo số lượng đơn vị cơ sở (baseQuantity = sellingQuantity * conversionFactor).
            deductItems.add(PosSaleDeductItemRequest.builder()
                    .orderItemId(lineId.toString())
                    .merchantProductId(variantId)
                    .quantity(baseQuantity)
                    .build());
        }

        // 4. Atomic Inventory Deduction via InventoryReservationApi
        PosSaleDeductRequest deductRequest = PosSaleDeductRequest.builder()
                .orderId(orderId.toString())
                .storeId(storeId)
                .idempotencyKey("ORDER_DEDUCT_" + orderId)
                .items(deductItems)
                .occurredAt(LocalDateTime.now())
                .build();

        PosSaleDeductResponse deductResponse = null;
        if (!reservation) {
            try {
                deductResponse = inventoryReservationApi.deductForSale(deductRequest);
            } catch (Exception e) {
                log.error("Trừ kho thất bại cho đơn hàng {}: {}", orderId, e.getMessage());
                throw new StockInsufficientException("Kho hàng không đủ hoặc lỗi trừ tồn kho: " + e.getMessage());
            }

            if (deductResponse == null) {
                throw new StockInsufficientException(
                        "Dịch vụ kho không phản hồi kết quả trừ kho cho đơn hàng: " + orderId);
            }

            String status = deductResponse.getStatus();
            if (!"SUCCESS".equalsIgnoreCase(status)
                    && !"BYPASS_UNTRACKED".equalsIgnoreCase(status)
                    && !"IDEMPOTENT_SKIPPED".equalsIgnoreCase(status)) {
                log.error("Trừ kho không thành công: orderId={}, status={}, message={}",
                        orderId, status, deductResponse.getMessage());
                throw new StockInsufficientException(
                        "Kho hàng không đủ để thực hiện đơn hàng: " + deductResponse.getMessage());
            }

            applyCostSnapshots(preparedOrderItems, deductResponse);
            for (var item : preparedOrderItems)
                item.setCostEvidenceStatus(
                        "UNTRACKED".equals(item.getInventoryTrackingMode()) ? "LEGACY_UNTRACKED_UNVALUED"
                                : "LEGACY_SALE_SNAPSHOT");

            if (deductResponse.getCreatedMovementIds() != null && !deductResponse.getCreatedMovementIds().isEmpty()) {
                try {
                    String movementsJson = objectMapper.writeValueAsString(deductResponse.getCreatedMovementIds());
                    for (OrderItem item : preparedOrderItems) {
                        item.setBatchDeductionMetadata(movementsJson);
                    }
                } catch (Exception ex) {
                    log.warn("Không thể serialize metadata trừ kho: {}", ex.getMessage());
                }
            }

        }
        Order order = Order.builder()
                .id(orderId)
                .inventoryFulfillmentMode(reservation ? "RESERVATION" : "LEGACY_IMMEDIATE")
                .reservationId(reservation
                        && preparedOrderItems.stream().anyMatch(i -> !"UNTRACKED".equals(i.getInventoryTrackingMode()))
                                ? orderId
                                : null)
                .inventoryFulfillmentStatus(
                        reservation
                                ? (preparedOrderItems.stream()
                                        .anyMatch(i -> !"UNTRACKED".equals(i.getInventoryTrackingMode())) ? "HELD"
                                                : "NO_PHYSICAL_STOCK_REQUIRED")
                                : "LEGACY_DEDUCTED")
                .storeId(storeId)
                .merchantId(merchantId)
                .customerId(request.getCustomerId())
                .cashierKeycloakUserId(com.posadvance.platform.common.security.SecurityUtils.getCurrentKeycloakUserId())
                .currencyCode(allCurrenciesKnown ? currencyCode : null)
                .orderCode(orderCode)
                .paymentMethod(paymentMethod)
                .totalAmount(totalAmount)
                .status(initialStatus)
                .build();

        for (OrderItem item : preparedOrderItems) {
            order.addItem(item);
        }
        // Only NEW CASH rows receive server-owned offline provenance, in this insertion
        // transaction.
        // Legacy fixture constructors without Finance keep null and remain
        // cancellation-ineligible.
        if (paymentMethod == PaymentMethod.CASH && financeApi != null) {
            String reference = financeApi.prepareNewOfflineOrder(orderId.toString(), merchantId, storeId);
            if (!com.posadvance.platform.finance.api.OfflinePaymentReference.matches(orderId.toString(), reference))
                throw new IllegalStateException("Finance did not issue offline payment provenance");
            order.setPaymentReference(reference);
        }

        // Chốt ngân sách khuyến mãi nguyên tử trong cùng transaction checkout:
        // claim thất bại (hết ngân sách/hết hiệu lực) rollback cả trừ kho và đơn.
        // Idempotent theo (promotion, ORDER, orderId) nên retry không trừ hai lần.
        for (var entry : promotionDiscounts.entrySet()) {
            if (entry.getValue().signum() > 0) {
                promotionClaims().claim(merchantId, entry.getKey(), "ORDER", orderId.toString(), entry.getValue());
            }
        }
        Order saved = orderRepository.saveAndFlush(order);
        if (paymentMethod == PaymentMethod.DEBT) {
            // Ghi nợ cùng transaction checkout: lỗi ghi nợ rollback cả đơn/trừ kho.
            if (customerDebt == null) throw new BusinessException("CUSTOMER_DEBT_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
            customerDebt.chargeForOrder(UUID.fromString(merchantId), UUID.fromString(request.getCustomerId()),
                    saved.getId(), saved.getTotalAmount(), "Ghi nợ đơn " + saved.getOrderCode());
            // Doanh thu ghi nhận khi bán ghi nợ: Nợ 131/Có doanh thu+VAT
            // (nghĩa vụ cùng transaction, ghi sổ sau commit). Trả nợ sau này
            // chỉ Nợ tiền/Có 131, đóng đơn không ghi lại doanh thu.
            if (salesPosting != null) {
                java.math.BigDecimal cogs = java.math.BigDecimal.ZERO;
                boolean cogsKnown = saved.getItems() != null;
                if (cogsKnown) for (OrderItem i : saved.getItems()) {
                    if (i.getLineCogs() != null) cogs = cogs.add(i.getLineCogs());
                    else if (!"SERVICE".equals(i.getProductKind())) { cogsKnown = false; break; }
                }
                salesPosting.postReceivableSale(merchantId, storeId, saved.getId().toString(),
                        saved.getTotalAmount(), saved.getTotalTaxableBase(), saved.getTotalVatAmount(),
                        saved.getCashierKeycloakUserId(),
                        java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")),
                        cogsKnown ? cogs : null, request.getCustomerId());
            }
        }
        if (reservation && saved.getReservationId() != null) {
            cartEntityManager.lock(saved, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
            var stock = saved.getItems().stream().filter(i -> !"UNTRACKED".equals(i.getInventoryTrackingMode()))
                    .map(i -> new com.posadvance.platform.inventory.api.InventoryHoldApi.Line(i.getId(),
                            i.getMerchantProductId(), i.getQuantity(), i.getConfigurationId()))
                    .toList();
            var held = com.posadvance.platform.order.internal.cart.OrderReservationAuthority.within(saved,
                    cartEntityManager,
                    () -> holds.hold(new com.posadvance.platform.inventory.api.InventoryHoldApi.Hold(merchantId,
                            storeId, "ORDER", orderId, 1, "CHECKOUT_HOLD_" + orderId, stock)));
            if (!saved.getReservationId().equals(held.id()) || !"HELD".equals(held.status()))
                throw new IllegalStateException("ORDER_REQUIRED_HOLD_MISSING");
        }

        // Lưu vết phân bổ lô (OrderLotAllocation) khi sản phẩm thuộc LOT_TRACKED
        if (deductResponse != null && deductResponse.getLotAllocations() != null
                && !deductResponse.getLotAllocations().isEmpty() && orderLotAllocationRepository != null) {
            for (var alloc : deductResponse.getLotAllocations()) {
                com.posadvance.platform.order.internal.entity.OrderLotAllocation allocation = com.posadvance.platform.order.internal.entity.OrderLotAllocation
                        .builder()
                        .orderId(saved.getId())
                        .orderItemId(alloc.getOrderItemId() != null ? UUID.fromString(alloc.getOrderItemId()) : null)
                        .merchantId(merchantId)
                        .storeId(storeId)
                        .merchantProductId(alloc.getMerchantProductId())
                        .lotId(alloc.getLotId())
                        .allocatedQty(alloc.getAllocatedQty())
                        .unitCost(alloc.getUnitCost())
                        .pickingPolicy(alloc.getPickingPolicy() != null ? alloc.getPickingPolicy() : "FEFO")
                        .certaintyLevel(
                                alloc.getCertaintyLevel() != null ? alloc.getCertaintyLevel() : "POLICY_ASSUMED")
                        .build();
                orderLotAllocationRepository.saveAndFlush(allocation);
            }
            log.info("Đã lưu {} bản ghi phân bổ lô (OrderLotAllocation) cho đơn hàng {}",
                    deductResponse.getLotAllocations().size(), saved.getId());
        }

        // Bind idempotency key to orderId in the exact same ACID commit
        if (idempotencyKey != null && !idempotencyKey.isBlank() && idempotencyRepository != null) {
            int attached = idempotencyRepository.attachOrderIdWithFencing(
                    merchantId, "CREATE_ORDER", idempotencyKey.trim(), saved.getId(), claimToken);
            if (claimToken != null && attached == 0) {
                log.error(
                        "Fencing check failed during local order commit: lease lost for key={}. Rolling back transaction.",
                        idempotencyKey);
                throw new IllegalStateException(
                        "Quyền xử lý (Idempotency Lease) đã bị thu hồi do quá hạn. Giao dịch bị hủy bỏ.");
            }
            log.info("Bound orderId={} to idempotency key={} in local commit (rowsAffected={})", saved.getId(),
                    idempotencyKey, attached);
        }

        log.info("Đã lưu đơn hàng local thành công: orderId={}, orderCode={}, totalAmount={}, status={}",
                saved.getId(), saved.getOrderCode(), saved.getTotalAmount(), saved.getStatus());
        return saved;
    }


    private com.posadvance.platform.order.internal.repository.OrderPaymentAllocationRepository paymentAllocations;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void paymentAllocationContract(
            com.posadvance.platform.order.internal.repository.OrderPaymentAllocationRepository paymentAllocations) {
        this.paymentAllocations = paymentAllocations;
    }

    /** Phan bo thanh toan da ghi cua don (replay checkout 6A-4b + bien nhan). */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public List<CartContracts.Payment> readPayments(UUID orderId) {
        if (orderId == null || paymentAllocations == null)
            return List.of();
        return paymentAllocations.findByOrderIdOrderBySequenceNoAsc(orderId).stream()
                .map(a -> new CartContracts.Payment(a.getPaymentMethod().name(), a.getAmount(), a.getReference()))
                .toList();
    }

    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public String orderCode(UUID orderId) {
        if (orderId == null)
            return null;
        return orderRepository.findById(orderId).map(Order::getOrderCode).orElse(null);
    }

    /**
     * 6A-4b confirm/fulfill gio FROZEN: dung don tu evidence da chot o
     * Freeze (gia/khuyen mai/VAT/don vi snapshot, khong tinh lai theo
     * cau hinh song), orderId = frozenOrderId de claim khuyen mai da
     * chot o Freeze gan dung don, commit hold ton da giu (movement SALE
     * + COGS + phan bo lo tu Inventory), ghi allocation thanh toan ket
     * hop toi da 2 phuong thuc va ghi no phan DEBT qua CustomerDebtApi
     * trong cung transaction. Loi bat ky rollback toan bo: gio van
     * FROZEN, hold/claim con nguyen de thu lai hoac unfreeze.
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public Order confirmFrozenCheckout(com.posadvance.platform.order.internal.cart.PreparedCartCheckout source,
            List<CartContracts.Payment> payments) {
        if (source == null || cartEntityManager == null)
            throw new IllegalStateException("CART_CHECKOUT_SOURCE_REQUIRED");
        var evidence = source.requireFrozenLocked(cartEntityManager);
        String merchantId = source.merchantId();
        String storeId = source.storeId();
        if (operationalShifts != null)
            operationalShifts.fence(merchantId, storeId);
        if (evidence.lines().isEmpty() || evidence.lines().size() > 100
                || !"VND".equals(evidence.currencyCode()) || evidence.frozenOrderId() == null)
            throw new IllegalStateException("CART_CHECKOUT_EVIDENCE_INVALID");
        var existing = orderRepository.findById(evidence.frozenOrderId());
        if (existing.isPresent()) {
            var o = existing.get();
            if (!merchantId.equals(o.getMerchantId()) || !storeId.equals(o.getStoreId())
                    || o.getTotalAmount().compareTo(evidence.total()) != 0)
                throw new IllegalStateException("CART_ORDER_RESULT_MISMATCH");
            return o;
        }
        BigDecimal cash = BigDecimal.ZERO, transfer = BigDecimal.ZERO, debt = BigDecimal.ZERO;
        for (var p : payments) {
            switch (p.method()) {
                case "CASH" -> cash = cash.add(p.amount());
                case "MANUAL_TRANSFER" -> transfer = transfer.add(p.amount());
                case "DEBT" -> debt = debt.add(p.amount());
                default -> throw new BusinessException("CART_PAYMENT_METHOD_INVALID", HttpStatus.BAD_REQUEST);
            }
        }
        if (cash.add(transfer).add(debt).compareTo(evidence.total()) != 0)
            throw new BusinessException("CART_PAYMENT_TOTAL_MISMATCH", HttpStatus.BAD_REQUEST);
        if (debt.signum() > 0 && (source.customerId() == null || source.customerId().isBlank()))
            throw new BusinessException("CART_DEBT_CUSTOMER_REQUIRED", HttpStatus.BAD_REQUEST);
        if (!payments.isEmpty() && paymentAllocations == null)
            throw new BusinessException("PAYMENT_ALLOCATION_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        if (evidence.reservationId() != null && holds == null)
            throw new BusinessException("RESERVATION_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);

        List<OrderItem> items = new ArrayList<>();
        BigDecimal taxable = BigDecimal.ZERO, vat = BigDecimal.ZERO, discount = BigDecimal.ZERO;
        for (var line : evidence.lines()) {
            var c = line.calculation();
            if (c == null || c.productName() == null)
                throw new IllegalStateException("CART_CHECKOUT_EVIDENCE_INVALID");
            boolean tracked = Boolean.TRUE.equals(c.trackInventory());
            var item = OrderItem.builder()
                    .id(line.lineId())
                    .merchantProductId(line.productId())
                    .sku(c.sku() != null ? c.sku() : line.productId())
                    .productName(c.productName())
                    .baseUnit(c.baseUnitCode())
                    .sellingUnit(c.unitCode())
                    .sellingQuantity(line.quantity())
                    .conversionFactor(c.conversionRate())
                    .baseQuantity(c.baseQuantity())
                    .productKind(c.productKind())
                    .configurationId(line.configurationId())
                    .inventoryTrackingMode(tracked ? "TRACKED" : "UNTRACKED")
                    .costEvidenceStatus(tracked ? "PENDING_PHYSICAL_COMMIT" : "UNTRACKED_COST_CONTRACT_REQUIRED")
                    .quantity(line.quantity())
                    .unitPrice(c.unitPriceAfterDiscount())
                    .baseUnitPrice(c.unitPrice())
                    .lineDiscountTotal(c.lineDiscountTotal())
                    .promotionSnapshot(promotionSnapshotJson(c))
                    .promotionUnitCode(c.promotionId() == null ? null : c.unitCode())
                    .promotionNominalDiscount(c.promotionId() == null ? null
                            : c.nominalUnitDiscount().multiply(line.quantity()).setScale(2, java.math.RoundingMode.HALF_UP))
                    .promotionAppliedDiscount(c.lineDiscountTotal())
                    .promotionCappedByLegalLimit(c.cappedByLegalLimit())
                    .promotionConcentratedProgram(c.concentratedProgram())
                    .lineTotal(c.linePayable())
                    .batchDeductionMetadata("[]")
                    .taxCategory(c.taxCategory())
                    .taxRateCode(c.taxRateCode())
                    .vatRate(c.vatRateFraction())
                    .taxableBase(c.taxableBase())
                    .vatAmount(c.vatAmount())
                    .vatClassificationCode(c.vatClassificationCode())
                    .vatTaxTreatment(c.vatTaxTreatment())
                    .vatRatePercent(c.vatRatePercent())
                    .vatEinvoiceTaxCode(c.vatEinvoiceTaxCode())
                    .build();
            items.add(item);
            taxable = taxable.add(c.taxableBase() == null ? BigDecimal.ZERO : c.taxableBase());
            vat = vat.add(c.vatAmount() == null ? BigDecimal.ZERO : c.vatAmount());
            discount = discount.add(c.lineDiscountTotal() == null ? BigDecimal.ZERO : c.lineDiscountTotal());
        }
        PaymentMethod primary = payments.isEmpty() ? PaymentMethod.CASH
                : PaymentMethod.valueOf(payments.get(0).method());
        Order order = Order.builder()
                .id(evidence.frozenOrderId())
                .inventoryFulfillmentMode("RESERVATION")
                .reservationId(evidence.reservationId())
                .inventoryFulfillmentStatus(evidence.reservationId() == null
                        ? "NO_PHYSICAL_STOCK_REQUIRED" : "HELD")
                .storeId(storeId)
                .merchantId(merchantId)
                .customerId(source.customerId())
                .cashierKeycloakUserId(com.posadvance.platform.common.security.SecurityUtils.getCurrentKeycloakUserId())
                .currencyCode(evidence.currencyCode())
                .orderCode(orderCodeGenerator.nextOrderCode())
                .paymentMethod(primary)
                .totalAmount(evidence.total())
                .totalTaxableBase(taxable)
                .totalVatAmount(vat)
                .totalOrderDiscount(discount)
                .taxCalculationStatus("CALCULATED")
                .snapshotVersion("6A-4B")
                .taxPointAt(java.time.Instant.now())
                .status(OrderStatus.COMPLETED)
                .build();
        for (var item : items)
            order.addItem(item);
        order.setTaxQuoteSnapshot(taxSnapshotJson(order, evidence));
        Order saved = orderRepository.saveAndFlush(order);

        int sequence = 1;
        java.util.List<com.posadvance.platform.order.internal.entity.OrderPaymentAllocation> allocations =
                new ArrayList<>();
        for (var p : payments) {
            allocations.add(paymentAllocations.saveAndFlush(
                    com.posadvance.platform.order.internal.entity.OrderPaymentAllocation.builder()
                            .order(saved)
                            .merchantId(merchantId)
                            .storeId(storeId)
                            .paymentMethod(PaymentMethod.valueOf(p.method()))
                            .amount(p.amount())
                            .sequenceNo(sequence++)
                            .reference(p.reference())
                            .build()));
        }

        // Tiền thực thu (tiền mặt/chuyển khoản) ghi vào Finance theo từng phân
        // bổ, cùng transaction checkout và TRƯỚC khi commit tồn/ghi nợ: Finance
        // từ chối thì rollback toàn bộ, không sót đơn/tồn/nợ. Phần DEBT không
        // sinh tiền thu. Thiếu Finance mà có tiền thực thu thì fail-closed.
        String actorMembershipId = allocations.stream()
                .anyMatch(a -> a.getPaymentMethod() != PaymentMethod.DEBT
                        && a.getAmount().signum() > 0)
                ? com.posadvance.platform.common.security.SecurityUtils.getCurrentMembershipId()
                : null;
        for (var allocation : allocations) {
            if (allocation.getPaymentMethod() == PaymentMethod.DEBT
                    || allocation.getAmount().signum() <= 0)
                continue;
            if (financeApi == null || allocation.getId() == null)
                throw new BusinessException("FINANCE_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
            financeApi.recordCheckoutCollectedPayment(allocation.getId().toString(),
                    saved.getId().toString(), merchantId, storeId,
                    allocation.getAmount(), allocation.getPaymentMethod().name(),
                    actorMembershipId);
        }

        if (evidence.reservationId() != null) {
            var committed = holds.commitOwned(new com.posadvance.platform.inventory.api.InventoryHoldApi.Transition(
                    evidence.reservationId(), 1, "CART_COMMIT:" + evidence.id(), saved.getId()));
            if (!"COMMITTED".equals(committed.state().status()))
                throw new IllegalStateException("RESERVATION_STATE_CHANGED");
            applyFrozenCosts(saved, committed);
            saved.setInventoryFulfillmentStatus("COMMITTED");
            orderRepository.saveAndFlush(saved);
        }

        if (debt.signum() > 0) {
            if (customerDebt == null)
                throw new BusinessException("CUSTOMER_DEBT_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
            customerDebt.chargeForOrder(UUID.fromString(merchantId), UUID.fromString(source.customerId()),
                    saved.getId(), debt, "Ghi nợ đơn " + saved.getOrderCode());
        }
        if (salesPosting != null && evidence.total().signum() > 0) {
            BigDecimal cogs = BigDecimal.ZERO;
            boolean cogsKnown = true;
            for (OrderItem i : saved.getItems()) {
                if (i.getLineCogs() != null)
                    cogs = cogs.add(i.getLineCogs());
                else if (!"SERVICE".equals(i.getProductKind())) { cogsKnown = false; break; }
            }
            salesPosting.postSplitSale(merchantId, storeId, saved.getId().toString(),
                    saved.getTotalAmount(), saved.getTotalTaxableBase(), saved.getTotalVatAmount(),
                    cash, transfer, debt,
                    saved.getCashierKeycloakUserId(),
                    java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")),
                    cogsKnown ? cogs : null, source.customerId());
        }
        log.info("Checkout frozen thanh cong: orderId={}, orderCode={}, total={}, payments={}",
                saved.getId(), saved.getOrderCode(), saved.getTotalAmount(), payments.size());
        return saved;
    }

    private void applyFrozenCosts(Order saved,
            com.posadvance.platform.inventory.api.InventoryHoldApi.CommitResult committed) {
        Map<UUID, OrderItem> byId = new HashMap<>();
        for (var item : saved.getItems())
            byId.put(item.getId(), item);
        for (var cost : committed.costs()) {
            var item = byId.get(cost.sourceLineId());
            if (item == null)
                continue;
            item.setLineCogs(cost.lineCogs());
            item.setBaseCogs(cost.unitCost());
            item.setCostEvidenceStatus(cost.lineCogs() == null
                    ? "MISSING_COST_EVIDENCE" : "RESERVATION_COMMIT_SNAPSHOT");
            if (cost.movementId() != null) {
                try {
                    item.setBatchDeductionMetadata(objectMapper.writeValueAsString(List.of(cost.movementId())));
                } catch (Exception ex) {
                    log.warn("Khong serialize movement metadata: {}", ex.getMessage());
                }
            }
            if (orderLotAllocationRepository != null) {
                for (var lot : cost.lots()) {
                    orderLotAllocationRepository.saveAndFlush(
                            com.posadvance.platform.order.internal.entity.OrderLotAllocation.builder()
                                    .orderId(saved.getId())
                                    .orderItemId(item.getId())
                                    .merchantId(saved.getMerchantId())
                                    .storeId(saved.getStoreId())
                                    .merchantProductId(item.getMerchantProductId())
                                    .lotId(lot.lotId())
                                    .allocatedQty(lot.quantity())
                                    .unitCost(cost.unitCost())
                                    .pickingPolicy(lot.pickingPolicy() != null ? lot.pickingPolicy() : "FEFO")
                                    .certaintyLevel("RESERVATION_COMMIT")
                                    .build());
                }
            }
        }
    }

    private String promotionSnapshotJson(CartContracts.LineCalculation c) {
        if (c.promotionId() == null)
            return null;
        try {
            return objectMapper.writeValueAsString(List.of(Map.ofEntries(
                    Map.entry("promotionId", c.promotionId()),
                    Map.entry("promotionName", c.promotionName() == null ? "" : c.promotionName()),
                    Map.entry("unitCode", c.unitCode()),
                    Map.entry("nominalUnitDiscount", c.nominalUnitDiscount()),
                    Map.entry("appliedUnitDiscount", c.appliedUnitDiscount()),
                    Map.entry("cappedByLegalLimit", Boolean.TRUE.equals(c.cappedByLegalLimit())),
                    Map.entry("concentratedProgram", Boolean.TRUE.equals(c.concentratedProgram())))));
        } catch (Exception e) {
            throw new IllegalStateException("PROMOTION_SNAPSHOT_SERIALIZE_FAILED", e);
        }
    }

    private String taxSnapshotJson(Order order, CartContracts.Preparation evidence) {
        try {
            return objectMapper.writeValueAsString(Map.of(
                    "orderId", order.getId().toString(),
                    "merchantId", order.getMerchantId(),
                    "storeId", order.getStoreId(),
                    "currency", evidence.currencyCode(),
                    "snapshotVersion", "6A-4B",
                    "preparationId", evidence.id().toString()));
        } catch (Exception e) {
            throw new IllegalStateException("TAX_SNAPSHOT_SERIALIZE_FAILED", e);
        }
    }

    /**
     * Explicit provider rejection only, never an unknown network outcome.
     * Lock, stock compensation and FAILED must commit or roll back together.
     */
    @Transactional(rollbackFor = Exception.class)
    public void failRejectedPayment(UUID orderId) {
        Order order = orderRepository.findByIdWithLock(orderId)
                .orElseThrow(() -> new com.posadvance.platform.order.internal.exception.OrderNotFoundException(
                        "Không tìm thấy đơn hàng: " + orderId));
        if (order.getStatus() == OrderStatus.FAILED)
            return;
        if (!"LEGACY_IMMEDIATE".equals(order.getInventoryFulfillmentMode()))
            throw new IllegalStateException("LEGACY_FULFILLMENT_CLASSIFICATION_REQUIRED");
        if (order.getStatus() != OrderStatus.PENDING && order.getStatus() != OrderStatus.AWAITING_PAYMENT) {
            throw new com.posadvance.platform.order.internal.exception.OrderInvalidStateException(
                    "Không thể bù trừ thanh toán cho trạng thái: " + order.getStatus());
        }
        if (order.getItems() == null || order.getItems().isEmpty()) {
            throw new IllegalStateException("Không thể bù trừ đơn hàng thiếu dòng sản phẩm");
        }
        var items = order.getItems().stream().map(i -> PosSaleDeductItemRequest.builder()
                .orderItemId(i.getId().toString()).merchantProductId(i.getMerchantProductId())
                .quantity(i.getQuantity()).unitCost(i.getBaseCogs()).build()).toList();

        List<com.posadvance.platform.inventory.api.dto.LotAllocationResultDto> lotRevertDtos = Collections.emptyList();
        if (orderLotAllocationRepository != null) {
            var allocations = orderLotAllocationRepository.findByOrderId(orderId);
            if (!allocations.isEmpty()) {
                lotRevertDtos = allocations.stream()
                        .map(a -> com.posadvance.platform.inventory.api.dto.LotAllocationResultDto.builder()
                                .lotId(a.getLotId())
                                .merchantProductId(a.getMerchantProductId())
                                .allocatedQty(a.getAllocatedQty())
                                .unitCost(a.getUnitCost())
                                .build())
                        .toList();
            }
        }

        var reverted = inventoryReservationApi.revertSale(PosSaleRevertRequest.builder()
                .orderId(orderId.toString()).merchantId(order.getMerchantId()).storeId(order.getStoreId())
                .idempotencyKey("REVERT_" + orderId).reason("Explicit payment provider rejection")
                .items(items)
                .lotAllocations(lotRevertDtos)
                .build());
        if (reverted == null || !("SUCCESS".equalsIgnoreCase(reverted.getStatus())
                || "BYPASS_UNTRACKED".equalsIgnoreCase(reverted.getStatus())
                || "IDEMPOTENT_SKIPPED".equalsIgnoreCase(reverted.getStatus()))) {
            throw new IllegalStateException("Không thể hoàn tồn kho khi cổng thanh toán từ chối");
        }
        order.setStatus(OrderStatus.FAILED);
        orderRepository.saveAndFlush(order);
    }

    private void applyCostSnapshots(List<OrderItem> items, PosSaleDeductResponse response) {
        List<PosSaleItemCostSnapshot> snapshots = response.getCostSnapshots();
        if (snapshots == null || snapshots.size() != items.size()) {
            throw new IllegalStateException("Inventory must return a cost snapshot for every checkout line");
        }
        Map<String, PosSaleItemCostSnapshot> byLine = new HashMap<>();
        for (PosSaleItemCostSnapshot cost : snapshots) {
            if (cost == null || cost.orderItemId() == null || byLine.put(cost.orderItemId(), cost) != null) {
                throw new IllegalStateException("Inventory returned missing or duplicate cost line identity");
            }
        }
        for (OrderItem item : items) {
            PosSaleItemCostSnapshot cost = byLine.get(item.getId().toString());
            BigDecimal expectedInventoryQty = item.getBaseQuantity() != null ? item.getBaseQuantity() : item.getQuantity();
            if (cost == null || !Objects.equals(cost.merchantProductId(), item.getMerchantProductId())
                    || cost.quantity() == null || cost.quantity().compareTo(expectedInventoryQty) != 0
                    || cost.unitCost() == null || cost.unitCost().signum() < 0) {
                throw new IllegalStateException("Inventory returned an invalid unit-cost snapshot for checkout line");
            }
            if (cost.tracked()) {
                if (cost.movementId() == null || response.getCreatedMovementIds() == null
                        || !response.getCreatedMovementIds().contains(cost.movementId())) {
                    throw new IllegalStateException("TRACKED cost must reference the recorded SALE movement");
                }
            } else if (cost.unitCost().signum() != 0 || cost.movementId() != null) {
                throw new IllegalStateException("UNTRACKED cost must preserve the zero/unvalued policy");
            }
            item.setBaseCogs(cost.unitCost());
        }
    }

    /**
     * Gom giảm giá theo promotion từ bằng chứng quote phía server. Ưu tiên
     * appliedPromotions (chênh đơn giá trước/sau × số lượng); quote cũ chỉ có
     * promotion đơn lẻ thì dùng lineDiscountTotal của dòng. Không suy diễn
     * giảm giá khi quote không mang promotion.
     */
    private static void collectPromotionDiscounts(PriceQuoteResponse quote, BigDecimal quantity,
                                                  Map<String, BigDecimal> promotionDiscounts) {
        boolean collected = false;
        if (quote.getAppliedPromotions() != null) {
            for (var detail : quote.getAppliedPromotions()) {
                if (detail == null || detail.getPromotionId() == null
                        || !Boolean.TRUE.equals(detail.getApplied())
                        || detail.getUnitPriceBefore() == null || detail.getUnitPriceAfter() == null) continue;
                BigDecimal discount = detail.getUnitPriceBefore().subtract(detail.getUnitPriceAfter())
                        .multiply(quantity);
                if (discount.signum() > 0) {
                    promotionDiscounts.merge(detail.getPromotionId(), discount, BigDecimal::add);
                    collected = true;
                }
            }
        }
        if (!collected && quote.getPromotion() != null && quote.getPromotion().getPromotionId() != null
                && Boolean.TRUE.equals(quote.getPromotion().getApplied())
                && quote.getLineDiscountTotal() != null && quote.getLineDiscountTotal().signum() > 0) {
            promotionDiscounts.merge(quote.getPromotion().getPromotionId(),
                    quote.getLineDiscountTotal(), BigDecimal::add);
        }
    }
    static String requireProductKind(String productKind) {
        if (!"GOODS".equals(productKind) && !"SERVICE".equals(productKind)) {
            throw new BusinessException("PRODUCT_KIND_REQUIRED", HttpStatus.CONFLICT);
        }
        return productKind;
    }

}
