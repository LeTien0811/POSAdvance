package com.posadvance.platform.order.internal.service;

import org.springframework.http.HttpStatus;

import com.posadvance.platform.common.exception.BusinessException;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.catalog.api.price.PriceCalculationApi;
import com.posadvance.platform.common.exception.PermanentBusinessConflictException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.finance.api.FinanceApi;
import com.posadvance.platform.finance.api.PaymentInitializationApi;
import com.posadvance.platform.finance.api.dto.CreatePaymentCommand;
import com.posadvance.platform.finance.api.dto.PaymentLinkResult;
import com.posadvance.platform.inventory.api.InventoryReservationApi;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductItemRequest;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductResponse;
import com.posadvance.platform.inventory.api.dto.PosSaleRevertRequest;
import com.posadvance.platform.order.api.dto.OrderSummaryDto;
import com.posadvance.platform.order.internal.dto.request.ConfirmDirectPaymentRequest;
import com.posadvance.platform.order.internal.dto.request.CreateOrderRequest;
import com.posadvance.platform.order.internal.dto.response.OrderItemResponse;
import com.posadvance.platform.order.internal.dto.response.OrderResponse;
import com.posadvance.platform.order.internal.dto.response.OrderSummaryResponse;
import com.posadvance.platform.order.internal.entity.Order;
import com.posadvance.platform.order.internal.entity.OrderItem;
import com.posadvance.platform.order.internal.enums.OrderStatus;
import com.posadvance.platform.order.internal.enums.PaymentMethod;
import com.posadvance.platform.order.internal.exception.*;
import com.posadvance.platform.order.internal.repository.OrderRepository;
import com.posadvance.platform.order.internal.service.checkout.OrderCheckoutTransactionService;
import com.posadvance.platform.order.internal.service.idempotency.OrderIdempotencyService;
import com.posadvance.platform.order.internal.util.OrderCodeGenerator;
import jakarta.persistence.criteria.Predicate;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.posadvance.platform.order.internal.service.idempotency.OrderIdempotencyService.ClaimResult;
import com.posadvance.platform.order.internal.service.idempotency.OrderIdempotencyService.ClaimStatus;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
public class OrderServiceImpl implements OrderService {
    @org.springframework.beans.factory.annotation.Autowired
    private com.posadvance.platform.finance.api.shift.OperationalShiftGate operationalShifts;

    private com.posadvance.platform.order.internal.service.checkout.ReservationOrderLifecycle reservationLifecycle;
    @org.springframework.beans.factory.annotation.Autowired
    public void reservationLifecycle(com.posadvance.platform.order.internal.service.checkout.ReservationOrderLifecycle lifecycle){this.reservationLifecycle=lifecycle;}
    private com.posadvance.platform.accounting.api.SalesPostingApi salesPostingApi;
    @org.springframework.beans.factory.annotation.Autowired(required=false) public void salesPostingApi(com.posadvance.platform.accounting.api.SalesPostingApi api){this.salesPostingApi=api;}
    private void postSaleToAccounting(Order order,String actor){ if(salesPostingApi==null) return;
        // COGS snapshot: cộng lineCogs bất biến; hàng hóa thiếu lineCogs thì null (chưa đủ bằng chứng).
        java.math.BigDecimal cogs = java.math.BigDecimal.ZERO; boolean cogsKnown = order.getItems()!=null;
        if (cogsKnown) for (OrderItem i : order.getItems()) {
            if (i.getLineCogs()!=null) cogs=cogs.add(i.getLineCogs());
            else if (!"SERVICE".equals(i.getProductKind())) { cogsKnown=false; break; }
        }
        salesPostingApi.postPaidSale(order.getMerchantId(),order.getStoreId(),order.getId().toString(),order.getTotalAmount(),order.getTotalTaxableBase(),order.getTotalVatAmount(),order.getPaymentMethod()==PaymentMethod.CASH,actor,order.getTaxPointAt()!=null?java.time.LocalDate.ofInstant(order.getTaxPointAt(),java.time.ZoneId.of("Asia/Ho_Chi_Minh")):(order.getCreatedAt()!=null?order.getCreatedAt().toLocalDate():java.time.LocalDate.now()), cogsKnown?cogs:null); }

    public OrderServiceImpl(OrderRepository orderRepository,PriceCalculationApi priceCalculationApi,org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.catalog.api.CatalogApi> catalogApi,InventoryReservationApi inventoryReservationApi,PaymentInitializationApi paymentInitializationApi,FinanceApi financeApi,AuthorizationApi authorizationApi,OrderCodeGenerator orderCodeGenerator,ObjectMapper objectMapper,OrderCheckoutTransactionService orderCheckoutTransactionService,OrderIdempotencyService orderIdempotencyService,com.posadvance.platform.order.internal.repository.OrderLotAllocationRepository orderLotAllocationRepository){
        this.orderRepository=orderRepository;
        this.priceCalculationApi=priceCalculationApi;
        this.catalogApiProvider=catalogApi;
        this.inventoryReservationApi=inventoryReservationApi;
        this.paymentInitializationApi=paymentInitializationApi;
        this.financeApi=financeApi;
        this.authorizationApi=authorizationApi;
        this.orderCodeGenerator=orderCodeGenerator;
        this.objectMapper=objectMapper;
        this.orderCheckoutTransactionService=orderCheckoutTransactionService;
        this.orderIdempotencyService=orderIdempotencyService;
        this.orderLotAllocationRepository=orderLotAllocationRepository;
    }


    @org.springframework.beans.factory.annotation.Autowired
    private com.posadvance.platform.common.context.CurrentActorContextProvider actors;

    private final OrderRepository orderRepository;
    private final PriceCalculationApi priceCalculationApi;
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

    private final InventoryReservationApi inventoryReservationApi;
    private final PaymentInitializationApi paymentInitializationApi;
    private final FinanceApi financeApi;
    private final AuthorizationApi authorizationApi;
    private final OrderCodeGenerator orderCodeGenerator;
    private final ObjectMapper objectMapper;
    private final OrderCheckoutTransactionService orderCheckoutTransactionService;
    private final OrderIdempotencyService orderIdempotencyService;
    private final com.posadvance.platform.order.internal.repository.OrderLotAllocationRepository orderLotAllocationRepository;
    private org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.price.api.PromotionClaimApi> promotionClaimsProvider;
    @org.springframework.beans.factory.annotation.Autowired
    public void promotionClaimContract(org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.price.api.PromotionClaimApi> claims){this.promotionClaimsProvider=claims;}

    /** Hoàn ngân sách khuyến mãi khi hủy đơn; thiếu bean thì 503 để không hủy mà ngân sách vẫn bị giữ. */
    private void releasePromotionClaims(Order order) {
        var provider = promotionClaimsProvider == null ? null : promotionClaimsProvider.getIfUnique();
        if (provider == null) throw new com.posadvance.platform.common.exception.BusinessException(
                "PROMOTION_CLAIM_PROVIDER_UNAVAILABLE", org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE);
        // Hủy trước hoàn tất mới hoàn suất, idempotent theo
        // (claimId, releaseRef); trả hàng sau hoàn tất không qua đường này.
        provider.releaseForSource(order.getMerchantId(), "ORDER", order.getId().toString(),
                "ORDER_CANCEL:" + order.getId());
    }

    @Override
    public OrderResponse createOrder(CreateOrderRequest request, String merchantId) {
        String storeId = request.getStoreId();
        log.info("Bắt đầu xử lý checkout đơn hàng: merchantId={}, storeId={}, method={}, idempotencyKey={}",
                merchantId, storeId, request.getPaymentMethod(), request.getIdempotencyKey());

        // 1. Kiểm tra quyền truy cập chi nhánh (Store Authorization Fail-Closed)
        validateStoreAccess(merchantId, storeId);

        // 2. Kiểm soát Idempotency nếu client cung cấp Idempotency-Key: ATOMIC CLAIM
        // BEFORE ANY SIDE EFFECTS
        String idempotencyKey = request.getIdempotencyKey();
        boolean hasIdempotency = (idempotencyKey != null && !idempotencyKey.isBlank()
                && orderIdempotencyService != null);
        String claimToken = null;

        if (hasIdempotency) {
            ClaimResult<OrderResponse> claim = orderIdempotencyService
                    .claimOrRecover(merchantId, "CREATE_ORDER", idempotencyKey, request, OrderResponse.class);

            if (claim
                    .status() == com.posadvance.platform.order.internal.service.idempotency.OrderIdempotencyService.ClaimStatus.COMPLETED
                    && claim.cachedResponse() != null) {
                log.info("Idempotent replay: Trả về kết quả OrderResponse đã lưu cho key={}", idempotencyKey);
                return claim.cachedResponse();
            }

            claimToken = claim.claimToken();

            if (claim
                    .status() == ClaimStatus.ORDER_EXISTS
                    && claim.record() != null && claim.record().getOrderId() != null) {
                UUID existingOrderId = claim.record().getOrderId();
                log.info(
                        "Idempotent recovery: Đơn hàng đã được commit trước đó với orderId={}, phục hồi trả về kết quả",
                        existingOrderId);
                Order existingOrder = orderRepository.findById(existingOrderId)
                        .orElseThrow(
                                () -> new OrderNotFoundException("Không tìm thấy đơn hàng đã lưu: " + existingOrderId));
                OrderResponse resp = mapToResponse(existingOrder);
                orderIdempotencyService.completeClaim(merchantId, "CREATE_ORDER", idempotencyKey, resp, 200,
                        claimToken);
                return resp;
            }
        }

        PaymentMethod paymentMethod;
        try {
            paymentMethod = (request.getPaymentMethod() != null)
                    ? PaymentMethod.valueOf(request.getPaymentMethod().toUpperCase().trim())
                    : PaymentMethod.CASH;
        } catch (Exception ex) {
            if (hasIdempotency) {
                orderIdempotencyService.failClaim(merchantId, "CREATE_ORDER", idempotencyKey, ex.getMessage(),
                        claimToken);
            }
            throw new IllegalArgumentException("Phương thức thanh toán không hợp lệ: " + request.getPaymentMethod());
        }

        if (paymentMethod == PaymentMethod.CASH || paymentMethod == PaymentMethod.MANUAL_TRANSFER || paymentMethod == PaymentMethod.DEBT) {
            // Thanh toán tại quầy: Toàn bộ quá trình là DB transaction local nguyên tử (kèm
            // bind idempotency key)
            try {
                Order savedOrder = orderCheckoutTransactionService.prepareAndCommitLocalOrder(request, merchantId,
                        storeId, idempotencyKey, claimToken);
                OrderResponse response = mapToResponse(savedOrder);
                if (hasIdempotency) {
                    orderIdempotencyService.completeClaim(merchantId, "CREATE_ORDER", idempotencyKey, response, 200,
                            claimToken);
                }
                return response;
            } catch (Exception ex) {
                if (hasIdempotency) {
                    orderIdempotencyService.failClaim(merchantId, "CREATE_ORDER", idempotencyKey, ex.getMessage(),
                            claimToken);
                }
                throw ex;
            }
        } else {
            // Thanh toán trực tuyến (PayOS QR - TRANSFER / CARD):
            // BƯỚC 1: DB Transaction 1 - Trừ tồn kho, lưu Order (ở trạng thái PENDING) và
            // bind idempotency key nguyên tử
            Order savedOrder;
            try {
                savedOrder = orderCheckoutTransactionService.prepareAndCommitLocalOrder(request, merchantId, storeId,
                        idempotencyKey, claimToken);
            } catch (Exception ex) {
                if (hasIdempotency) {
                    orderIdempotencyService.failClaim(merchantId, "CREATE_ORDER", idempotencyKey, ex.getMessage(),
                            claimToken);
                }
                throw ex;
            }

            // BƯỚC 2: NGOÀI TRANSACTION - Gọi PayOS qua Internet (KHÔNG GIỮ JDBC
            // CONNECTION)
            try {
                OrderResponse response = processOnlinePayment(savedOrder, merchantId, storeId);
                if (hasIdempotency) {
                    orderIdempotencyService.completeClaim(merchantId, "CREATE_ORDER", idempotencyKey, response, 200,
                            claimToken);
                }
                return response;
            } catch (Exception ex) {
                if (hasIdempotency && savedOrder.getStatus() == OrderStatus.FAILED) {
                    orderIdempotencyService.failClaim(merchantId, "CREATE_ORDER", idempotencyKey, ex.getMessage(),
                            claimToken);
                }
                throw ex;
            }
        }
    }

    @Override
    public com.posadvance.platform.order.internal.dto.response.CheckoutAttemptResponse inspectCheckout(
            CreateOrderRequest request, String merchantId) {
        validateStoreAccess(merchantId, request.getStoreId());
        if (orderIdempotencyService == null) {
            throw new IllegalStateException("Dịch vụ idempotency không khả dụng");
        }
        return orderIdempotencyService.inspectCheckout(merchantId, request);
    }

    private OrderResponse doCreateOrder(CreateOrderRequest request, String merchantId, String storeId) {
        // 2. Bước giao dịch DB Local: Kiểm tra tính hợp lệ sản phẩm, giá bán, trừ kho
        // nguyên tử, lưu đơn hàng
        // Gọi qua Spring Proxy của OrderCheckoutTransactionService để đảm bảo ACID
        // boundary thật sự
        Order savedOrder = orderCheckoutTransactionService.prepareAndCommitLocalOrder(request, merchantId, storeId);

        PaymentMethod paymentMethod = savedOrder.getPaymentMethod();

        // 3. Xử lý thanh toán ngoài DB transaction (PayOS call is NEVER inside ACID DB
        // transaction)
        if (paymentMethod == PaymentMethod.CASH || paymentMethod == PaymentMethod.MANUAL_TRANSFER || paymentMethod == PaymentMethod.DEBT) {
            log.info("Đơn hàng thanh toán tại quầy (CASH/MANUAL_TRANSFER) hoàn tất bước tạo: orderId={}, orderCode={}",
                    savedOrder.getId(), savedOrder.getOrderCode());
            return mapToResponse(savedOrder);
        } else {
            // Thanh toán online qua PayOS (TRANSFER / CARD)
            return processOnlinePayment(savedOrder, merchantId, storeId);
        }
    }

    private OrderResponse processOnlinePayment(Order order, String merchantId, String storeId) {
        log.info("Gọi cổng thanh toán PayOS ngoài DB transaction cho orderId={}", order.getId());

        CreatePaymentCommand paymentCommand = new CreatePaymentCommand(
                order.getId().toString(),
                merchantId,
                storeId,
                order.getTotalAmount(),
                order.getPaymentMethod().name(),
                "Thanh toan don hang " + order.getOrderCode());

        PaymentLinkResult paymentResult;
        boolean networkOrTimeoutError = false;
        String errorMessage = null;

        try {
            paymentResult = paymentInitializationApi.createPaymentLink(paymentCommand);
        } catch (Exception e) {
            log.error("Lỗi khi kết nối cổng PayOS: orderId={}, error={}", order.getId(), e.getMessage());
            networkOrTimeoutError = true;
            errorMessage = e.getMessage();
            paymentResult = null;
        }

        // 1. Thành công: Provider xác nhận đã khởi tạo link thanh toán
        if (paymentResult != null && paymentResult.success() && paymentResult.checkoutUrl() != null) {
            Order updatedOrder = updateOrderStatusAndQrUrl(order.getId(), OrderStatus.AWAITING_PAYMENT,
                    paymentResult.checkoutUrl());
            log.info("Sinh mã PayOS QR thành công: orderId={}, qrUrl={}", updatedOrder.getId(),
                    updatedOrder.getQrUrl());
            return mapToResponse(updatedOrder);
        }

        // 2. KẾT QUẢ CHƯA XÁC ĐỊNH (Network Timeout, SocketTimeout, Connection error,
        // 502/504):
        // KHÔNG COI TIMEOUT LÀ XÁC NHẬN THẤT BẠI TỪ PROVIDER!
        // KHÔNG HOÀN KHO! KHÔNG ĐƯA ORDER SANG FAILED!
        // Giữ nguyên Order ở trạng thái AWAITING_PAYMENT với tồn kho đã trừ để
        // late-webhook hoặc Scheduler xử lý.
        if (networkOrTimeoutError || paymentResult == null || isUnknownOutcomeMessage(paymentResult.message())) {
            String reason = (errorMessage != null) ? errorMessage
                    : (paymentResult != null ? paymentResult.message() : "Network Timeout");
            log.warn(
                    "PayOS initialization outcome is UNKNOWN for orderId={}: {}. BẢO LƯU ĐƠN HÀNG Ở TRẠNG THÁI AWAITING_PAYMENT VÀ GIỮ NGUYÊN TỒN KHO DỰ TRỮ.",
                    order.getId(), reason);

            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.GATEWAY_TIMEOUT,
                    "Không thể nhận phản hồi từ cổng thanh toán PayOS (kết quả chưa xác định). Đơn hàng đã được lưu và bảo toàn tồn kho để chờ đối soát/webhook.");
        }

        // 3. THẤT BẠI ĐÃ ĐƯỢC PROVIDER XÁC NHẬN (Explicit Provider Rejection):
        // Provider trả về lỗi dứt khoát (ví dụ: tài khoản chưa kích hoạt, số tiền không
        // hợp lệ...)
        String errorMsg = (paymentResult != null && paymentResult.message() != null)
                ? paymentResult.message()
                : "PayOS service unavailable";
        log.error("PayOS xác nhận từ chối khởi tạo: orderId={}, reason={}. Bù trừ hoàn kho và chuyển đơn sang FAILED.",
                order.getId(), errorMsg);

        // One proxied local transaction: lock the authoritative Order, restore stock
        // and mark FAILED together. Provider I/O above remains outside that
        // transaction.
        orderCheckoutTransactionService.failRejectedPayment(order.getId());
        // The local transaction has committed FAILED. This detached checkout
        // snapshot also drives the idempotency claim failure handling above.
        order.setStatus(OrderStatus.FAILED);

        throw new FinanceServiceException(
                "Thanh toán thất bại: Thu ngân chưa thiết lập hoặc chưa xác thực tài khoản PayOS (" + errorMsg + ")");
    }

    private boolean isUnknownOutcomeMessage(String message) {
        if (message == null)
            return true;
        String lower = message.toLowerCase();
        return lower.contains("timeout") || lower.contains("timed out")
                || lower.contains("connection") || lower.contains("connect")
                || lower.contains("504") || lower.contains("502")
                || lower.contains("unavailable") || lower.contains("unknown")
                || lower.contains("gián đoạn");
    }

    private void compensateStock(Order order) {
        if (inventoryReservationApi == null) {
            log.error("Dịch vụ kho không khả dụng khi hoàn kho bù trừ cho orderId={}", order.getId());
            throw new IllegalStateException(
                    "Hệ thống kho (InventoryReservationApi) không khả dụng. Không thể hoàn trả tồn kho.");
        }
        if (order.getItems() == null || order.getItems().isEmpty()) {
            throw new com.posadvance.platform.common.exception.OrderCancellationStockEvidenceMissingException();
        }

        List<PosSaleDeductItemRequest> revertItems = new ArrayList<>();
        if (order.getItems() != null) {
            for (OrderItem item : order.getItems()) {
                revertItems.add(PosSaleDeductItemRequest.builder()
                        .orderItemId(item.getId().toString())
                        .merchantProductId(item.getMerchantProductId())
                        .quantity(item.getQuantity())
                        .unitCost(item.getBaseCogs())
                        .build());
            }
        }

        List<com.posadvance.platform.inventory.api.dto.LotAllocationResultDto> lotRevertDtos = Collections.emptyList();
        if (orderLotAllocationRepository != null) {
            var allocations = orderLotAllocationRepository.findByOrderId(order.getId());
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

        PosSaleRevertRequest revertRequest = PosSaleRevertRequest.builder()
                .orderId(order.getId().toString())
                .merchantId(order.getMerchantId())
                .storeId(order.getStoreId())
                .idempotencyKey("REVERT_" + order.getId())
                .reason("Payment link creation failed, cancelled, or timed out")
                .items(revertItems)
                .lotAllocations(lotRevertDtos)
                .build();

        PosSaleDeductResponse revertResponse;
        try {
            revertResponse = inventoryReservationApi.revertSale(revertRequest);
        } catch (Exception ex) {
            log.error("Lỗi nghiêm trọng khi gọi revertSale cho orderId={}: {}", order.getId(), ex.getMessage());
            throw new IllegalStateException(
                    "Không thể hoàn trả tồn kho cho đơn hàng " + order.getId() + ": " + ex.getMessage(), ex);
        }

        if (revertResponse == null) {
            log.error("Dịch vụ kho trả về null khi hoàn kho cho orderId={}", order.getId());
            throw new IllegalStateException(
                    "Dịch vụ kho không phản hồi kết quả hoàn tồn kho cho đơn hàng " + order.getId());
        }

        String status = revertResponse.getStatus();
        if (!"SUCCESS".equalsIgnoreCase(status)
                && !"BYPASS_UNTRACKED".equalsIgnoreCase(status)
                && !"IDEMPOTENT_SKIPPED".equalsIgnoreCase(status)) {
            log.error("Hoàn kho bù trừ thất bại cho orderId={}: status={}, message={}",
                    order.getId(), status, revertResponse.getMessage());
            throw new IllegalStateException(
                    "Hoàn kho bù trừ thất bại cho đơn hàng " + order.getId() + ": " + revertResponse.getMessage());
        }

        log.info("Đã hoàn kho bù trừ thành công cho đơn hàng: orderId={}, status={}", order.getId(), status);
    }

    @Transactional
    public Order updateOrderStatusAndQrUrl(UUID orderId, OrderStatus status, String qrUrl) {
        Order order = orderRepository.findByIdWithLock(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Không tìm thấy đơn hàng với ID: " + orderId));
        requireLegalTransition(order, status);
        order.setStatus(status);
        order.setQrUrl(qrUrl);
        return orderRepository.save(order);
    }

    @Transactional
    public void updateOrderStatus(UUID orderId, OrderStatus status) {
        Order order = orderRepository.findByIdWithLock(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Không tìm thấy đơn hàng với ID: " + orderId));
        requireLegalTransition(order, status);
        order.setStatus(status);
        orderRepository.save(order);
    }

    /** Fail-closed lifecycle guard: terminal orders (incl. CANCELLED/EXPIRED) are never resurrected. */
    static void requireLegalTransition(Order order, OrderStatus target) {
        if (target == null) {
            throw new IllegalArgumentException("target status must not be null");
        }
        if (order.getStatus() != target && !order.getStatus().canTransitionTo(target)) {
            throw new OrderInvalidStateException(
                    "Invalid order transition from " + order.getStatus() + " to " + target + " for order " + order.getId());
        }
    }

    private static final Set<String> ORDER_SORT_ALLOWLIST = Set.of("createdAt", "totalAmount", "orderCode", "status");

    /** Stable, bounded paging for ORD-08: allowlisted sort + unique id tie-breaker, size clamped to [1,100]. */
    static Pageable normalizeOrderPageable(Pageable pageable) {
        if (pageable == null || pageable.isUnpaged()) {
            return PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id")));
        }
        Sort sort = Sort.unsorted();
        for (Sort.Order o : pageable.getSort()) {
            if (!ORDER_SORT_ALLOWLIST.contains(o.getProperty())) {
                throw new IllegalArgumentException("Unsupported order sort field: " + o.getProperty());
            }
            sort = sort.and(Sort.by(o.getDirection(), o.getProperty()));
        }
        if (sort.isUnsorted()) {
            sort = Sort.by(Sort.Direction.DESC, "createdAt");
        }
        sort = sort.and(Sort.by(Sort.Direction.DESC, "id"));
        int size = Math.min(100, Math.max(1, pageable.getPageSize()));
        return PageRequest.of(Math.max(0, pageable.getPageNumber()), size, sort);
    }

    /** Escape LIKE wildcards so keyword search matches literally (ORD-08). */
    static String escapeLikePattern(String keyword) {
        return keyword.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderResponse> getOrders(String merchantId) {
        var access = validateOrderRead(merchantId, null);
        String keycloakUserId = access.subject();

        log.info("Lấy danh sách đơn hàng cho merchantId={}", merchantId);
        boolean isAdminOrOwner = access.merchantWide();
        String actorStoreId = actors.current().storeId();

        List<Order> orders;
        if (!isAdminOrOwner) {
            if (actorStoreId == null || actorStoreId.isBlank()) {
                log.warn("Staff {} cố gắng xem danh sách đơn hàng khi chưa được phân công chi nhánh", keycloakUserId);
                throw new StoreAccessDeniedException("Nhân viên chưa được phân công chi nhánh hoạt động");
            }
            log.info("Nhân viên bị giới hạn chi nhánh: lọc đơn hàng theo storeId={}", actorStoreId);
            requireOrderReadStoreAccess(merchantId, keycloakUserId, actorStoreId);
            orders = orderRepository.findByMerchantIdAndStoreIdOrderByCreatedAtDesc(merchantId, actorStoreId);
        } else {
            orders = orderRepository.findByMerchantIdOrderByCreatedAtDesc(merchantId);
        }
        if (!isAdminOrOwner && !access.storeWide()) {
            orders = orders.stream().filter(o -> keycloakUserId.equals(o.getCashierKeycloakUserId())).toList();
        }
        return orders.stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<OrderSummaryResponse> getOrders(
            String merchantId,
            String view,
            String storeId,
            OrderStatus status,
            PaymentMethod paymentMethod,
            String customerId,
            LocalDateTime fromTime,
            LocalDateTime toTime,
            String keyword,
            Pageable pageable) {
        if (fromTime != null && toTime != null && fromTime.isAfter(toTime)) {
            throw new IllegalArgumentException("fromTime must not be after toTime");
        }
        pageable = normalizeOrderPageable(pageable);
        var access = validateOrderRead(merchantId, storeId);
        String keycloakUserId = access.subject();
        boolean isAdminOrOwner = access.merchantWide();
        String actorStoreId = actors.current().storeId();

        final String effectiveStoreId;
        if (!isAdminOrOwner) {
            if (storeId != null && !storeId.isBlank()) {
                // Verify staff has access to requested store via AuthorizationApi (supports
                // multi-store managers)
                AuthorizationDecisionDto decision = authorizationApi.checkStoreAccess(keycloakUserId, storeId.trim());
                if (decision == null || !decision.allowed()) {
                    log.warn("Staff {} cố gắng xem đơn hàng của store [{}] khi không có quyền FGA", keycloakUserId,
                            storeId);
                    throw new StoreAccessDeniedException(
                            "Nhân viên không có quyền truy cập dữ liệu của chi nhánh: " + storeId);
                }
                effectiveStoreId = storeId.trim();
            } else {
                if (actorStoreId == null || actorStoreId.isBlank()) {
                    log.warn("Staff {} không có store assignment cố gắng truy vấn đơn hàng", keycloakUserId);
                    throw new StoreAccessDeniedException("Nhân viên chưa được phân công chi nhánh hoạt động");
                }
                effectiveStoreId = actorStoreId;
            }
        } else {
            // Admin or Owner: can view across merchant or filter by store
            if ("STORE".equalsIgnoreCase(view)) {
                if (storeId == null || storeId.isBlank()) {
                    throw new IllegalArgumentException(
                            "storeId là bắt buộc khi xem đơn hàng theo phạm vi chi nhánh (view=STORE)");
                }
                effectiveStoreId = storeId.trim();
            } else {
                effectiveStoreId = (storeId != null && !storeId.isBlank()) ? storeId.trim() : null;
            }
        }

        if (!isAdminOrOwner) requireSelectedReadStore(actors.current(), effectiveStoreId);
        if (effectiveStoreId != null)
            requireOrderReadStoreAccess(merchantId, keycloakUserId, effectiveStoreId);

        boolean ownOnly = !isAdminOrOwner && !access.storeWide();
        Specification<Order> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("merchantId"), merchantId));
            if (ownOnly) {
                predicates.add(cb.equal(root.get("cashierKeycloakUserId"), keycloakUserId));
            }

            if (effectiveStoreId != null) {
                predicates.add(cb.equal(root.get("storeId"), effectiveStoreId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (paymentMethod != null) {
                predicates.add(cb.equal(root.get("paymentMethod"), paymentMethod));
            }
            if (customerId != null && !customerId.isBlank()) {
                predicates.add(cb.equal(root.get("customerId"), customerId.trim()));
            }
            if (fromTime != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), fromTime));
            }
            if (toTime != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), toTime));
            }
            if (keyword != null && !keyword.isBlank()) {
                String pattern = "%" + escapeLikePattern(keyword.trim().toLowerCase()) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("orderCode")), pattern, '\\'),
                        cb.like(cb.lower(root.get("customerId")), pattern, '\\')));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Order> orderPage = orderRepository.findAll(spec, pageable);

        return orderPage.map(OrderServiceImpl::toSummaryResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public OrderResponse getOrderByIdAndMerchantId(UUID orderId, String merchantId) {
        String keycloakUserId = validateCallerTenantAndPermission(merchantId, null);

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Không tìm thấy đơn hàng với ID: " + orderId));

        if (!order.getMerchantId().equals(merchantId)) {
            log.warn("Truy cập chéo Merchant bị chặn: Caller merchant [{}] truy cập order [{}] của merchant [{}]",
                    merchantId, orderId, order.getMerchantId());
            throw new OrderNotFoundException("Không tìm thấy đơn hàng với ID: " + orderId);
        }

        var access = validateOrderRead(merchantId, order.getStoreId());
        if (!access.merchantWide()) requireSelectedReadStore(actors.current(), order.getStoreId());
        if (!access.merchantWide() && !access.storeWide()
                && !keycloakUserId.equals(order.getCashierKeycloakUserId())) {
            throw new OrderNotFoundException("Không tìm thấy đơn hàng với ID: " + orderId);
        }
        requireOrderReadStoreAccess(merchantId, keycloakUserId, order.getStoreId());

        return mapToResponse(order);
    }

    @Override
    @Transactional
    public OrderResponse confirmDirectPayment(UUID orderId, ConfirmDirectPaymentRequest request, String merchantId) {
        String keycloakUserId = validateCallerTenantAndPermission(merchantId, null);
        AuthorizationDecisionDto confirmation = requireCashConfirmationPermission(merchantId, keycloakUserId);

        log.info("Thu ngân xác nhận thanh toán trực tiếp tại quầy: orderId={}, merchantId={}", orderId, merchantId);

        Order order = orderRepository.findByIdWithLock(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Không tìm thấy đơn hàng với ID: " + orderId));

        if (!order.getMerchantId().equals(merchantId)) {
            throw new StoreAccessDeniedException(
                    "Unauthorized: Bạn không có quyền thao tác trên đơn hàng của Merchant khác");
        }

        AuthorizationDecisionDto storeAccess = authorizationApi.checkStoreAccess(keycloakUserId, order.getStoreId());
        if (!sameConfirmationActor(storeAccess, merchantId, confirmation.membershipId())) {
            throw new StoreAccessDeniedException("STORE_ACCESS_DENIED: ORDER_PAYMENT_CONFIRM_ACCESS_DENIED");
        }
        if (operationalShifts != null) operationalShifts.fence(merchantId, order.getStoreId());
        boolean ownOnly = "OWN_CASH".equals(confirmation.reason());
        // Re-evaluate after acquiring the Order lock, and audit the actual resource.
        var resourcePermission = authorizationApi.authorize(
                ownOnly ? "ORDER_PAYMENT_CONFIRM_OWN" : "ORDER_PAYMENT_CONFIRM",
                "ORDER", order.getId().toString(), merchantId, order.getStoreId());
        if (!sameConfirmationActor(resourcePermission, merchantId, confirmation.membershipId()))
            throw new StoreAccessDeniedException("ORDER_PAYMENT_CONFIRM_ACCESS_DENIED");
        if (ownOnly && (!keycloakUserId.equals(order.getCashierKeycloakUserId())
                || order.getPaymentMethod() != PaymentMethod.CASH
                || request == null || !"CASH".equalsIgnoreCase(request.getPaymentMethod()))) {
            throw new StoreAccessDeniedException("ORDER_CASH_CONFIRM_OWN_ONLY");
        }

        if(!Set.of("LEGACY_IMMEDIATE","RESERVATION").contains(order.getInventoryFulfillmentMode()==null?"UNKNOWN":order.getInventoryFulfillmentMode()))
            throw new OrderInvalidStateException("ORDER_FULFILLMENT_CLASSIFICATION_REQUIRED");
        if("RESERVATION".equals(order.getInventoryFulfillmentMode())){
            if(reservationLifecycle==null || request==null || !"CASH".equalsIgnoreCase(request.getPaymentMethod()) || order.getPaymentMethod()!=PaymentMethod.CASH)
                throw new OrderInvalidStateException("RESERVATION_CASH_CONTRACT_REQUIRED");
            if(order.getStatus()==OrderStatus.PAID){reservationLifecycle.paid(order);return mapToResponse(order);}
        }
        if (order.getStatus() != OrderStatus.AWAITING_PAYMENT) {
            throw new OrderInvalidStateException(
                    "Chỉ có thể chốt thanh toán cho đơn hàng đang ở trạng thái AWAITING_PAYMENT (hiện tại: "
                            + order.getStatus() + ")");
        }

        // Cấm xác nhận thanh toán trực tiếp tại quầy đối với đơn online PayOS QR
        // (TRANSFER/CARD/BANK_TRANSFER)
        if (order.getPaymentMethod() == PaymentMethod.TRANSFER || order.getPaymentMethod() == PaymentMethod.CARD
                || order.getPaymentMethod() == PaymentMethod.BANK_TRANSFER) {
            throw new OrderInvalidStateException(
                    "Không thể xác nhận thanh toán trực tiếp tại quầy cho đơn hàng trực tuyến PayOS QR");
        }

        String targetMethod = (request.getPaymentMethod() != null && !request.getPaymentMethod().isBlank())
                ? request.getPaymentMethod().toUpperCase()
                : order.getPaymentMethod().name();

        if (!"CASH".equalsIgnoreCase(targetMethod) && !"MANUAL_TRANSFER".equalsIgnoreCase(targetMethod)) {
            throw new OrderInvalidStateException(
                    "Phương thức thanh toán trực tiếp tại quầy phải là CASH hoặc MANUAL_TRANSFER");
        }

        // Quyền sở hữu tài chính: Ghi nhận PaymentTransaction vào finance_schema qua
        // FinanceApi (Fail-Closed)
        if (financeApi == null) {
            log.error("Hệ thống tài chính FinanceApi không khả dụng khi chốt đơn trực tiếp: orderId={}", orderId);
            throw new IllegalStateException(
                    "Hệ thống tài chính không khả dụng. Không thể xác nhận thanh toán trực tiếp cho đơn hàng.");
        }

        try {
            financeApi.recordDirectPaymentTransaction(
                    order.getId().toString(),
                    merchantId,
                    order.getStoreId(),
                    order.getTotalAmount(),
                    targetMethod,
                    request != null ? request.getMoneyAccountId() : null,
                    confirmation.membershipId());
        } catch (Exception ex) {
            log.error("Lỗi khi ghi nhận giao dịch tài chính sang Finance cho orderId={}: {}", orderId, ex.getMessage(),
                    ex);
            throw new IllegalStateException(
                    "Không thể ghi nhận giao dịch tài chính sang phân hệ Finance: " + ex.getMessage(), ex);
        }

        if (com.posadvance.platform.finance.api.OfflinePaymentReference.matches(order.getId().toString(),
                order.getPaymentReference()))
            order.setPaymentReference(null);
        order.setStatus(OrderStatus.PAID);
        order.setPaymentMethod(PaymentMethod.valueOf(targetMethod));

        if("RESERVATION".equals(order.getInventoryFulfillmentMode()))reservationLifecycle.paid(order);
        Order saved = orderRepository.save(order);
        postSaleToAccounting(saved, keycloakUserId);
        log.info(
                "Cash confirmation recorded: orderId={}, merchantId={}, storeId={}, actor={}, membership={}, scope={}, paymentMethod={}, recordedAt={}",
                orderId, merchantId, order.getStoreId(), keycloakUserId, confirmation.membershipId(),
                ownOnly ? "OWN_CASH" : "STORE", targetMethod, java.time.Instant.now());
        return mapToResponse(saved);
    }

    @Override
    @Transactional
    public OrderResponse cancelOrder(UUID orderId,
            com.posadvance.platform.order.internal.dto.request.CancelOrderRequest request, String merchantId) {
        String keycloakUserId = validateCallerTenantAndPermission(merchantId, "ORDER_CANCEL");
        log.info("Yêu cầu hủy đơn hàng: orderId={}, merchantId={}, actor={}", orderId, merchantId, keycloakUserId);

        Order order = orderRepository.findByIdWithLock(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Không tìm thấy đơn hàng với ID: " + orderId));

        if (!order.getMerchantId().equals(merchantId)) {
            throw new StoreAccessDeniedException(
                    "Unauthorized: Bạn không có quyền thao tác trên đơn hàng của Merchant khác");
        }

        requireBackendStoreAccess(keycloakUserId, order.getStoreId());
        if (operationalShifts != null) {
            operationalShifts.fence(merchantId, order.getStoreId());
        }

        // 6A-5a: thu ngan chi huy don cua minh; don cua nguoi khac can
        // bang chung quan ly (ORDER_READ_STORE / doc toan Chuoi) + ly do.
        boolean ownOrder = keycloakUserId.equals(order.getCashierKeycloakUserId());
        if (!ownOrder) {
            boolean manager = allowsSelectedStoreRead("ORDER_READ_STORE", merchantId, order.getStoreId())
                    || hasMerchantWideReadScope(merchantId);
            if (!manager) {
                throw new StoreAccessDeniedException("ORDER_CANCEL_MANAGER_REQUIRED");
            }
            if (request == null || request.getReason() == null || request.getReason().isBlank()) {
                throw new com.posadvance.platform.common.exception.BusinessException(
                        "ORDER_CANCEL_MANAGER_REASON_REQUIRED",
                        org.springframework.http.HttpStatus.BAD_REQUEST);
            }
        }
        if (order.getStatus() == OrderStatus.CANCELLED) {
            // Retry huy don da huy: idempotent, khong bu tru/giai phong lai.
            return mapToResponse(order);
        }
        if (order.getStatus() == OrderStatus.COMPLETED) {
            // Owner dot 6: COMPLETED khong Void, di duong tra hang day du.
            throw new com.posadvance.platform.common.exception.BusinessException(
                    "ORDER_COMPLETED_REQUIRES_FULL_RETURN",
                    org.springframework.http.HttpStatus.CONFLICT);
        }
        if (order.getStatus().isTerminal()) {
            throw new OrderInvalidStateException(
                    "Không thể hủy đơn hàng đã ở trạng thái kết thúc: " + order.getStatus());
        }
        if (order.getStatus().isFinanciallyFinalized()) {
            throw new com.posadvance.platform.common.exception.BusinessException(
                    "ORDER_PAID_REQUIRES_RETURN_REFUND",
                    org.springframework.http.HttpStatus.CONFLICT);
        }

        boolean safe = false;
        if (financeApi != null) {
            try {
                // Finance reacquires the SAME Order lock in this transaction; it is retained
                // through compensation + CANCELLED commit. No detached check-then-cancel.
                safe = financeApi.canCancelUnpaidOrder(order.getId().toString(), order.getMerchantId(),
                        order.getStoreId());
            } catch (RuntimeException ex) {
                log.warn("Payment cancellation coordination unavailable for order {} ({})", orderId,
                        ex.getClass().getSimpleName());
            }
        }
        if (!safe)
            throw new com.posadvance.platform.common.exception.BusinessException(
                    "PAYMENT_SAFETY_UNVERIFIED: No authoritative permission for unpaid cancellation",
                    org.springframework.http.HttpStatus.CONFLICT);
        if("RESERVATION".equals(order.getInventoryFulfillmentMode())){
            if(reservationLifecycle==null)throw new IllegalStateException("RESERVATION_LIFECYCLE_REQUIRED");
            order.setStatus(OrderStatus.CANCELLED);orderRepository.saveAndFlush(order);reservationLifecycle.cancelled(order);
        }else if("LEGACY_IMMEDIATE".equals(order.getInventoryFulfillmentMode())){
            compensateStock(order);order.setStatus(OrderStatus.CANCELLED);
        }else throw new OrderInvalidStateException("ORDER_FULFILLMENT_CLASSIFICATION_REQUIRED");
        var cancelActor = actors == null ? null : actors.current();
        order.setCancelledByMembershipId(cancelActor == null ? null : cancelActor.membershipId());
        order.setCancelledAt(java.time.LocalDateTime.now());
        order.setCancellationReason(request == null ? null : request.getReason());
        // Hoàn ngân sách promotion nguyên tử cùng transaction hủy; release idempotent.
        releasePromotionClaims(order);
        return mapToResponse(orderRepository.save(order));
    }

    @Override
    @Transactional(noRollbackFor = PermanentBusinessConflictException.class)
    public void markOrderPaid(String orderIdStr, String paymentMethod) {
        UUID orderId;
        try {
            orderId = UUID.fromString(orderIdStr);
        } catch (IllegalArgumentException e) {
            log.error("Định dạng orderId không hợp lệ: {}", orderIdStr);
            throw new IllegalArgumentException("Định dạng orderId không hợp lệ: " + orderIdStr, e);
        }

        Order order = orderRepository.findByIdWithLock(orderId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Không tìm thấy đơn hàng khi nhận tín hiệu thanh toán thành công: " + orderIdStr));

        applyPaidTransition(order, paymentMethod);
    }

    @Override
    @Transactional(noRollbackFor = PermanentBusinessConflictException.class)
    public void markOrderPaidVerified(com.posadvance.platform.finance.api.event.PaymentCompletedEvent event) {
        if (event == null)
            throw new IllegalArgumentException("Payment evidence is required");
        UUID id = UUID.fromString(event.orderId());
        Order order = orderRepository.findByIdWithLock(id)
                .orElseThrow(() -> new IllegalArgumentException("Payment Order not found: " + id));
        if (event.storeId() == null || !event.storeId().equals(order.getStoreId())
                || (event.merchantId() != null && !event.merchantId().equals(order.getMerchantId()))
                || event.amount() == null || order.getTotalAmount() == null
                || event.amount().compareTo(order.getTotalAmount()) != 0) {
            throw new IllegalArgumentException("Payment evidence does not match Order Merchant/Store/amount");
        }
        applyPaidTransition(order, event.paymentMethod());
    }

    private void applyPaidTransition(Order order, String paymentMethod) {
        UUID orderId = order.getId();
        if(order.getInventoryFulfillmentMode()==null){
            // Preserve authoritative financial success on historical/provider callbacks, without guessing stock mode.
            order.setInventoryFulfillmentStatus("RECONCILIATION_REQUIRED");
            order.setInventoryFulfillmentError("ORDER_FULFILLMENT_CLASSIFICATION_REQUIRED");
        }
        // Tính Idempotent: Chỉ chuyển sang PAID nếu đang AWAITING_PAYMENT hoặc PENDING
        if (order.getStatus() == OrderStatus.AWAITING_PAYMENT || order.getStatus() == OrderStatus.PENDING) {
            if (com.posadvance.platform.finance.api.OfflinePaymentReference.matches(order.getId().toString(),
                    order.getPaymentReference()))
                order.setPaymentReference(null);
            order.setStatus(OrderStatus.PAID);
            if (paymentMethod != null && !paymentMethod.isBlank()) {
                try {
                    order.setPaymentMethod(PaymentMethod.valueOf(paymentMethod.toUpperCase()));
                } catch (Exception ignored) {
                }
            }
            orderRepository.save(order);
            // PayOS/webhook xác nhận thanh toán: ghi sổ như thanh toán trực tiếp
            // (Nợ 1121 ngân hàng trừ khi phương thức là tiền mặt); idempotent theo
            // event key nên callback lặp không tạo bút toán trùng, thất bại ghi sổ
            // được lưu thành nghĩa vụ bền vững theo DEC-ACC-02.
            postSaleToAccounting(order, "PAYMENT_CALLBACK");
            if("RESERVATION".equals(order.getInventoryFulfillmentMode())){
                if(reservationLifecycle==null)throw new IllegalStateException("RESERVATION_LIFECYCLE_REQUIRED");reservationLifecycle.paid(order);
            }
            log.info("Đã cập nhật đơn hàng {} thành PAID qua event thanh toán", orderId);
        } else if (order.getStatus() == OrderStatus.PAID) {
            log.info("Bỏ qua event do đơn hàng {} đã ở trạng thái PAID (idempotent skip)", orderId);
        } else if (order.getStatus() == OrderStatus.CANCELLED || order.getStatus() == OrderStatus.FAILED
                || order.getStatus() == OrderStatus.EXPIRED) {
            log.warn(
                    "LATE_PAYMENT DETECTED: Đơn hàng {} đã ở trạng thái kết thúc [{}] nhưng nhận được tín hiệu thanh toán thành công",
                    orderId, order.getStatus());
            throw new com.posadvance.platform.order.internal.exception.OrderAlreadyCancelledException(
                    orderId.toString(), order.getStatus().name());
        } else {
            log.warn("Không thể chuyển trạng thái sang PAID cho đơn hàng {}: trạng thái hiện tại là {}",
                    orderId, order.getStatus());
            throw new IllegalStateException("Không thể chuyển trạng thái sang PAID cho đơn hàng " + orderId
                    + " vì trạng thái hiện tại là " + order.getStatus());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<OrderSummaryDto> getOrder(String orderId) {
        String merchantId = SecurityUtils.getCurrentMerchantIdOptional();
        return getOrder(orderId, merchantId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<OrderSummaryDto> getOrder(String orderId, String merchantId) {
        if (orderId == null || orderId.isBlank()) {
            return Optional.empty();
        }
        try {
            UUID id = UUID.fromString(orderId);
            Optional<Order> orderOpt = orderRepository.findById(id);
            if (orderOpt.isEmpty()) {
                return Optional.empty();
            }
            Order order = orderOpt.get();

            if (merchantId == null || !merchantId.equals(order.getMerchantId())) {
                throw new StoreAccessDeniedException("Không có quyền truy cập đơn hàng của Merchant này");
            }
            var access = validateOrderRead(merchantId, order.getStoreId());
            String userId = access.subject();
            String storeId = order.getStoreId();
            if (storeId == null || storeId.isBlank()) {
                throw new StoreAccessDeniedException("Không xác định được Store của đơn hàng");
            }
            var actor = actors.current();
            if (!merchantId.equals(actor.merchantId()) || !userId.equals(actor.keycloakUserId())) {
                throw new StoreAccessDeniedException("Đơn hàng ngoài phạm vi assignment");
            }
            if (!access.merchantWide()) requireSelectedReadStore(actor, storeId);
            if (!access.merchantWide() && !access.storeWide() && !userId.equals(order.getCashierKeycloakUserId())) {
                throw new StoreAccessDeniedException("Không có quyền đọc đơn hàng của thu ngân khác");
            }
            requireOrderReadStoreAccess(merchantId, userId, storeId);


            return Optional.of(new OrderSummaryDto(
                    order.getId().toString(),
                    order.getMerchantId(),
                    order.getStoreId(),
                    order.getTotalAmount(),
                    order.getStatus().name(),
                    order.getCreatedAt() != null
                            ? order.getCreatedAt().atZone(java.time.ZoneId.systemDefault()).toInstant()
                            : java.time.Instant.now(),
                    order.getOrderCode(),
                    order.getPaymentMethod() != null ? order.getPaymentMethod().name() : null));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Map<String, OrderSummaryDto> getOrdersByIds(java.util.Collection<String> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return java.util.Map.of();
        }
        java.util.List<UUID> uuids = orderIds.stream()
                .filter(id -> id != null && !id.isBlank())
                .map(id -> {
                    try {
                        return UUID.fromString(id.trim());
                    } catch (Exception e) {
                        return null;
                    }
                })
                .filter(java.util.Objects::nonNull)
                .toList();

        if (uuids.isEmpty()) {
            return java.util.Map.of();
        }

        return orderRepository.findAllById(uuids).stream()
                .map(o -> new OrderSummaryDto(
                        o.getId().toString(),
                        o.getMerchantId(),
                        o.getStoreId(),
                        o.getTotalAmount(),
                        o.getStatus().name(),
                        o.getCreatedAt() != null ? o.getCreatedAt().atZone(java.time.ZoneId.systemDefault()).toInstant()
                                : java.time.Instant.now(),
                        o.getOrderCode(),
                        o.getPaymentMethod() != null ? o.getPaymentMethod().name() : null))
                .collect(java.util.stream.Collectors.toMap(OrderSummaryDto::orderId,
                        java.util.function.Function.identity(), (a, b) -> a));
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.List<OrderSummaryDto> findRecentPaidOrdersByStoreIds(java.util.Collection<String> storeIds,
            int limit) {
        if (storeIds == null || storeIds.isEmpty()) {
            return java.util.List.of();
        }
        org.springframework.data.domain.Pageable pageable = org.springframework.data.domain.PageRequest.of(0,
                Math.min(Math.max(limit, 1), 100));
        return orderRepository.findRecentByStoreIdsAndStatus(storeIds, OrderStatus.PAID, pageable).stream()
                .map(o -> new OrderSummaryDto(
                        o.getId().toString(),
                        o.getMerchantId(),
                        o.getStoreId(),
                        o.getTotalAmount(),
                        o.getStatus().name(),
                        o.getCreatedAt() != null ? o.getCreatedAt().atZone(java.time.ZoneId.systemDefault()).toInstant()
                                : java.time.Instant.now(),
                        o.getOrderCode(),
                        o.getPaymentMethod() != null ? o.getPaymentMethod().name() : null))
                .toList();
    }

    // PERMISSION_CONTRACT_GAP: broad and own-only confirmation need an explicit V2
    // scope contract.
    // Keep the existing exact codes and creator revalidation; POS_OPERATION is not
    // confirmation authority.
    private AuthorizationDecisionDto requireCashConfirmationPermission(String merchantId, String userId) {
        if (authorizationApi == null)
            throw new StoreAccessDeniedException("ORDER_PAYMENT_CONFIRM_ACCESS_DENIED");
        try {
            var broad = authorizationApi.checkPermission(merchantId, userId, "ORDER_PAYMENT_CONFIRM");
            // An absent response/outage is not a confirmed denial and must not trigger
            // fallback.
            if (broad == null)
                throw new StoreAccessDeniedException("ORDER_PAYMENT_CONFIRM_ACCESS_DENIED");
            if (broad.allowed()) {
                if (!sameConfirmationActor(broad, merchantId, broad.membershipId()))
                    throw new StoreAccessDeniedException("ORDER_PAYMENT_CONFIRM_ACCESS_DENIED");
                return new AuthorizationDecisionDto(true, "STORE", broad.merchantId(), broad.membershipId(),
                        broad.membershipType());
            }
            if ("OPERATIONAL_SHIFT_REQUIRED".equals(broad.reason())) {
                throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
            }
            var own = authorizationApi.checkPermission(merchantId, userId, "ORDER_PAYMENT_CONFIRM_OWN");
            if (own != null && "OPERATIONAL_SHIFT_REQUIRED".equals(own.reason())) {
                throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
            }
            if (!sameConfirmationActor(own, merchantId, own == null ? null : own.membershipId()))
                throw new StoreAccessDeniedException("ORDER_PAYMENT_CONFIRM_ACCESS_DENIED");
            return new AuthorizationDecisionDto(true, "OWN_CASH", own.merchantId(), own.membershipId(),
                    own.membershipType());
        } catch (BusinessException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new StoreAccessDeniedException("ORDER_PAYMENT_CONFIRM_ACCESS_DENIED");
        }
    }

    private boolean sameConfirmationActor(AuthorizationDecisionDto decision, String merchantId, String membershipId) {
        return decision != null && decision.allowed() && merchantId.equals(decision.merchantId())
                && membershipId != null && !membershipId.isBlank() && membershipId.equals(decision.membershipId());
    }


    /** Merchant-wide permission, hoặc fallback authorize đúng action tại Store đã xác minh binding. */
    private String validatePermissionMerchantOrStore(String merchantId, String permissionCode, String storeId) {
        String userId = validateCallerTenantAndPermission(merchantId, null);
        AuthorizationDecisionDto merchantDecision = authorizationApi.checkPermission(merchantId, userId, permissionCode);
        var currentActor = actors == null ? null : actors.current();
        if (merchantDecision != null && merchantDecision.allowed()
                && merchantId.equals(merchantDecision.merchantId())
                && merchantDecision.membershipId() != null && !merchantDecision.membershipId().isBlank()
                && (currentActor == null || currentActor.membershipId() == null
                    || currentActor.membershipId().equals(merchantDecision.membershipId()))) {
            return userId;
        }
        String effectiveStoreId = (storeId != null && !storeId.isBlank())
                ? storeId.trim() : SecurityUtils.getCurrentStoreId();
        if (effectiveStoreId == null || effectiveStoreId.isBlank()) {
            throw new StoreAccessDeniedException("PERMISSION_DENIED: " + permissionCode);
        }
        requireBackendStoreAccess(userId, effectiveStoreId);
        AuthorizationDecisionDto storeDecision = authorizationApi.authorize(
                permissionCode, "STORE", effectiveStoreId, merchantId, effectiveStoreId);
        var actor = actors == null ? null : actors.current();
        if (storeDecision == null || !storeDecision.allowed()
                || !merchantId.equals(storeDecision.merchantId())
                || storeDecision.membershipId() == null || storeDecision.membershipId().isBlank()
                || (actor != null && actor.membershipId() != null
                    && !actor.membershipId().equals(storeDecision.membershipId()))) {
            throw new StoreAccessDeniedException("PERMISSION_DENIED: " + permissionCode);
        }
        return userId;
    }


    static void requireSelectedReadStore(com.posadvance.platform.common.context.CurrentActorContext actor, String targetStoreId) {
        if (actor == null || targetStoreId == null || targetStoreId.isBlank()
                || !targetStoreId.equals(actor.storeId())) {
            throw new StoreAccessDeniedException("ORDER_READ_OUTSIDE_SELECTED_STORE");
        }
    }

    private record OrderReadAccess(String subject, boolean merchantWide, boolean storeWide) {}

    // Resolve the three read scopes once; a denied broader scope is never itself
    // proof of an own-read grant. Payment actions are not read grants.
    private OrderReadAccess validateOrderRead(String merchantId, String requestedStore) {
        String user = validateCallerTenantAndPermission(merchantId, null);
        var actor = actors == null ? null : actors.current();
        if (actor == null || actor.membershipId() == null || actor.membershipId().isBlank()
                || !merchantId.equals(actor.merchantId()) || !user.equals(actor.subject())) {
            throw new StoreAccessDeniedException("ORDER_READ_ACCESS_DENIED");
        }
        if (hasMerchantWideReadScope(merchantId)) return new OrderReadAccess(user, true, false);
        String store = requestedStore == null || requestedStore.isBlank() ? actor.storeId() : requestedStore.trim();
        requireSelectedReadStore(actor, store);
        requireOrderReadStoreAccess(merchantId, user, store);
        if (allowsSelectedStoreRead("ORDER_READ_STORE", merchantId, store)) {
            return new OrderReadAccess(user, false, true);
        }
        if (!allowsSelectedStoreRead("ORDER_READ_OWN", merchantId, store)
                && !allowsSelectedStoreRead("ORDER_READ", merchantId, store)) {
            throw new StoreAccessDeniedException("ORDER_READ_ACCESS_DENIED");
        }
        return new OrderReadAccess(user, false, false);
    }

    private void requireOrderReadStoreAccess(String merchantId, String user, String store) {
        var actor = actors == null ? null : actors.current();
        if (actor == null || actor.membershipId() == null || actor.membershipId().isBlank()
                || !merchantId.equals(actor.merchantId()) || !user.equals(actor.subject())
                || store == null || store.isBlank()) {
            throw new StoreAccessDeniedException("ORDER_READ_ACCESS_DENIED");
        }
        var decision = authorizationApi.checkStoreAccess(user, store);
        if (decision != null && !decision.allowed() && "OPERATIONAL_SHIFT_REQUIRED".equals(decision.reason())) {
            throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
        }
        if (decision == null || !decision.allowed() || !merchantId.equals(decision.merchantId())
                || !actor.membershipId().equals(decision.membershipId())) {
            throw new StoreAccessDeniedException("ORDER_READ_ACCESS_DENIED");
        }
    }

    private boolean allowsSelectedStoreRead(String action, String merchantId, String store) {
        var actor = actors.current();
        if (actor == null || actor.membershipId() == null || store == null || store.isBlank()
                || !store.equals(actor.storeId()) || !merchantId.equals(actor.merchantId())) return false;
        var decision = authorizationApi.authorize(action, "STORE", store, merchantId, store);
        if (decision != null && !decision.allowed() && "OPERATIONAL_SHIFT_REQUIRED".equals(decision.reason())) {
            throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
        }
        return decision != null && decision.allowed() && merchantId.equals(decision.merchantId())
                && actor.membershipId().equals(decision.membershipId());
    }

    private boolean hasMerchantWideReadScope(String merchantId) {
        // A STORE membership must never become Merchant-wide via selected-store fallback.
        var actor = actors == null ? null : actors.current();
        if (actor == null || actor.nativeStore() || actor.membershipId() == null || actor.membershipId().isBlank()
                || !merchantId.equals(actor.merchantId())
                || !("MERCHANT".equals(actor.membershipScope()) || "GROUP".equals(actor.membershipScope()))) return false;
        AuthorizationDecisionDto decision = authorizationApi.authorize(
                "ORDER_READ", "MERCHANT", merchantId, merchantId, null);
        return decision != null && decision.allowed() && merchantId.equals(decision.merchantId())
                && actor.membershipId().equals(decision.membershipId())
                && actor.membershipType() != null && actor.membershipType().equals(decision.membershipType());
    }

    private void validateStoreAccess(String merchantId, String storeId) {
        if (merchantId == null || merchantId.isBlank()) {
            throw new StoreAccessDeniedException("merchantId là bắt buộc cho mọi thao tác");
        }
        if (storeId == null || storeId.isBlank()) {
            throw new StoreAccessDeniedException("storeId là bắt buộc cho mọi đơn hàng");
        }

        // 1. Xác thực Tenant & Quyền ORDER_CREATE (Fail-Closed)
        String keycloakUserId = validatePermissionMerchantOrStore(merchantId, "ORDER_CREATE", storeId);
        if (keycloakUserId == null || keycloakUserId.isBlank()) {
            throw new StoreAccessDeniedException("Yêu cầu chưa xác thực: Không tìm thấy định danh người dùng");
        }

        // 2. Authorization API là bắt buộc (Fail-Closed)
        if (authorizationApi == null) {
            log.error("Dịch vụ AuthorizationApi không khả dụng khi kiểm tra store {}", storeId);
            throw new StoreAccessDeniedException("Dịch vụ phân quyền AuthorizationApi không khả dụng");
        }

        // Backend scope applies to owners too. Token roles/selected Store are not
        // evidence of ownership or assignment; AuthorizationApi resolves both.
        requireBackendStoreAccess(keycloakUserId, storeId);
    }

    private void requireBackendStoreAccess(String keycloakUserId, String storeId) {
        if (storeId == null || storeId.isBlank() || authorizationApi == null) {
            throw new StoreAccessDeniedException("Không thể xác minh quyền chi nhánh");
        }
        try {
            com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto decision = authorizationApi
                    .checkStoreAccess(keycloakUserId, storeId);
            if (decision == null) {
                log.error("Dịch vụ phân quyền trả về null cho user {} tại store {}", keycloakUserId, storeId);
                throw new StoreAccessDeniedException(
                        "Dịch vụ phân quyền không phản hồi hợp lệ cho chi nhánh: " + storeId);
            }
            if (!decision.allowed()) {
                if ("OPERATIONAL_SHIFT_REQUIRED".equals(decision.reason())) {
                    throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
                }
                log.warn("Quyền FGA bị từ chối cho user {} tại store {}: {}", keycloakUserId, storeId,
                        decision.reason());
                throw new StoreAccessDeniedException(
                        "Quyền FGA bị từ chối cho chi nhánh cửa hàng: " + storeId + " (" + decision.reason() + ")");
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("Dịch vụ phân quyền AuthorizationApi không khả dụng khi kiểm tra store {}: {}", storeId,
                    e.getMessage(), e);
            throw new StoreAccessDeniedException(
                    "Dịch vụ phân quyền không khả dụng: Không thể xác minh quyền chi nhánh (" + e.getMessage() + ")");
        }
    }

    private String validateCallerTenantAndPermission(String merchantId, String permissionCode) {
        if (merchantId == null || merchantId.isBlank()) {
            throw new StoreAccessDeniedException("merchantId là bắt buộc cho thao tác này");
        }

        // 1. Kiểm tra xác thực người dùng (Fail-Closed: Chưa xác thực -> Chặn)
        String keycloakUserId = SecurityUtils.getCurrentKeycloakUserId();
        if (keycloakUserId == null || keycloakUserId.isBlank()) {
            log.warn("Từ chối truy cập: Yêu cầu chưa xác thực người dùng (keycloakUserId is null/blank)");
            throw new StoreAccessDeniedException("Yêu cầu chưa xác thực: Không tìm thấy định danh người dùng");
        }

        // 2. Kiểm tra tính nhất quán Token với Merchant (Chống giả mạo X-Merchant-Id)
        org.springframework.security.core.Authentication auth = org.springframework.security.core.context.SecurityContextHolder
                .getContext().getAuthentication();
        if (auth instanceof org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken jwtAuth) {
            org.springframework.security.oauth2.jwt.Jwt jwt = jwtAuth.getToken();
            if (jwt.hasClaim("merchant_id")) {
                String tokenMerchantId = jwt.getClaimAsString("merchant_id");
                if (tokenMerchantId != null && !tokenMerchantId.isBlank() && !tokenMerchantId.equals(merchantId)) {
                    log.warn("Phát hiện giả mạo tenant: Token merchant_id [{}] không khớp với merchantId [{}]",
                            tokenMerchantId, merchantId);
                    throw new StoreAccessDeniedException("Forbidden: Token không khớp với Merchant ID được yêu cầu");
                }
            }
        }

        // 3. Xác minh membership và quyền FGA trong Merchant (áp dụng cho mọi trường
        // hợp, kể cả khi token thiếu claim merchant_id)
        if (permissionCode != null && !permissionCode.isBlank()) {
            try {
                AuthorizationDecisionDto decision = authorizationApi.checkPermission(merchantId, keycloakUserId,
                        permissionCode);
                if (decision == null) {
                    log.error("Dịch vụ phân quyền trả về null khi kiểm tra quyền {} cho user {} tại merchant {}",
                            permissionCode, keycloakUserId, merchantId);
                    throw new StoreAccessDeniedException(
                            "Dịch vụ phân quyền không phản hồi hợp lệ cho quyền: " + permissionCode);
                }
                if (!decision.allowed()) {
                    if ("OPERATIONAL_SHIFT_REQUIRED".equals(decision.reason())) {
                        throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
                    }
                    log.warn("Quyền FGA {} bị từ chối cho user {} tại merchant {}: {}",
                            permissionCode, keycloakUserId, merchantId, decision.reason());
                    throw new StoreAccessDeniedException(
                            "Quyền FGA bị từ chối: " + permissionCode + " (" + decision.reason() + ")");
                }
            } catch (BusinessException e) {
                throw e;
            } catch (Exception e) {
                log.error("Dịch vụ phân quyền AuthorizationApi không khả dụng khi kiểm tra permission {}: {}",
                        permissionCode, e.getMessage(), e);
                throw new StoreAccessDeniedException(
                        "Dịch vụ phân quyền không khả dụng: Không thể xác minh quyền (" + e.getMessage() + ")");
            }
        }

        return keycloakUserId;
    }

    private OrderResponse mapToResponse(Order order) {
        return toOrderResponse(order);
    }

    static OrderSummaryResponse toSummaryResponse(Order o) {
        return OrderSummaryResponse.builder()
                .id(o.getId())
                .storeId(o.getStoreId())
                .merchantId(o.getMerchantId())
                .customerId(o.getCustomerId())
                .orderCode(o.getOrderCode())
                .totalAmount(o.getTotalAmount())
                .paymentMethod(o.getPaymentMethod() != null ? o.getPaymentMethod().name() : null)
                .status(o.getStatus() != null ? o.getStatus().name() : null)
                .createdAt(o.getCreatedAt())
                .qrCodeUrl(o.getQrUrl())
                .totalItems(o.getItems() != null ? o.getItems().size() : 0)
                .build();
    }

    static OrderResponse toOrderResponse(Order order) {
        List<OrderItemResponse> itemResponses = (order.getItems() != null)
                ? order.getItems().stream().map(i -> OrderItemResponse.builder()
                        .id(i.getId())
                        .merchantProductId(i.getMerchantProductId())
                        .sku(i.getSku())
                        .productName(i.getProductName())
                        .baseUnit(i.getBaseUnit())
                        .sellingUnit(i.getSellingUnit() != null ? i.getSellingUnit() : i.getBaseUnit())
                        .sellingQuantity(i.getSellingQuantity() != null ? i.getSellingQuantity() : i.getQuantity())
                        .conversionFactor(i.getConversionFactor() != null ? i.getConversionFactor() : java.math.BigDecimal.ONE)
                        .baseQuantity(i.getBaseQuantity() != null ? i.getBaseQuantity() : i.getQuantity())
                        .unitConversionId(i.getUnitConversionId())
                        .unitConversionVersion(i.getUnitConversionVersion())
                        .quantity(i.getQuantity())
                        .unitPrice(i.getUnitPrice())
                        .baseCogs(i.getBaseCogs()).configurationId(i.getConfigurationId()).productKind(i.getProductKind()).inventoryTrackingMode(i.getInventoryTrackingMode()).costEvidenceStatus(i.getCostEvidenceStatus()).lineCogs(i.getLineCogs())
                        .lineTotal(i.getLineTotal())
                        .baseUnitPrice(i.getBaseUnitPrice())
                        .lineDiscountTotal(i.getLineDiscountTotal())
                        .promotionSnapshot(i.getPromotionSnapshot())
                        .build()).collect(Collectors.toList())
                : Collections.emptyList();

        return OrderResponse.builder()
                .inventoryFulfillmentMode(order.getInventoryFulfillmentMode()).inventoryFulfillmentStatus(order.getInventoryFulfillmentStatus()).reservationId(order.getReservationId()).inventoryFulfillmentError(order.getInventoryFulfillmentError())
                .id(order.getId())
                .storeId(order.getStoreId())
                .orderCode(order.getOrderCode())
                .cashierKeycloakUserId(order.getCashierKeycloakUserId())
                .totalAmount(order.getTotalAmount())
                .paymentMethod(order.getPaymentMethod() != null ? order.getPaymentMethod().name() : null)
                .status(order.getStatus().name())
                .returnStatus(order.getReturnStatus())
                .createdAt(order.getCreatedAt())
                .qrCodeUrl(order.getQrUrl())
                .items(itemResponses)
                .build();
    }
}

