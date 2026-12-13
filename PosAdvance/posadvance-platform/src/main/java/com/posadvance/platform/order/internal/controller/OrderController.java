package com.posadvance.platform.order.internal.controller;

import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.order.internal.dto.request.ConfirmDirectPaymentRequest;
import com.posadvance.platform.order.internal.dto.request.CreateOrderRequest;
import com.posadvance.platform.order.internal.dto.response.OrderResponse;
import com.posadvance.platform.order.internal.dto.response.OrderSummaryResponse;
import com.posadvance.platform.order.internal.enums.OrderStatus;
import com.posadvance.platform.order.internal.enums.PaymentMethod;
import com.posadvance.platform.order.internal.service.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping({ "/api/v1/orders", "/api/v1/orders/" })
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;
    private final CurrentActorContextProvider actorContextProvider;

    @PostMapping("/checkout-status")
    public ResponseEntity<com.posadvance.platform.order.internal.dto.response.CheckoutAttemptResponse> inspectCheckout(
            @Valid @RequestBody CreateOrderRequest request) {
        return ResponseEntity.ok(orderService.inspectCheckout(request, actorContextProvider.current().merchantId()));
    }

    @PostMapping
    public ResponseEntity<OrderResponse> createOrder(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKeyHeader,
            @Valid @RequestBody CreateOrderRequest request) {
        if ((request.getIdempotencyKey() == null || request.getIdempotencyKey().isBlank())
                && idempotencyKeyHeader != null && !idempotencyKeyHeader.isBlank()) {
            request.setIdempotencyKey(idempotencyKeyHeader.trim());
        }
        String merchantId = actorContextProvider.current().merchantId();
        log.info("Nhận yêu cầu tạo Order từ merchant: {}, store: {}, idempotencyKey: {}",
                merchantId, request.getStoreId(), request.getIdempotencyKey());

        OrderResponse response = orderService.createOrder(request, merchantId);
        return ResponseEntity.ok(response);
    }

    @GetMapping
    public ResponseEntity<Page<OrderSummaryResponse>> getOrders(
            @RequestParam(required = false) String view,
            @RequestParam(required = false) String storeId,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) PaymentMethod paymentMethod,
            @RequestParam(required = false) String customerId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime fromTime,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime toTime,
            @RequestParam(required = false) String keyword,
            @PageableDefault(page = 0, size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        String merchantId = actorContextProvider.current().merchantId();
        log.info("Nhận yêu cầu lấy danh sách Order phân trang: merchant={}, view={}, storeId={}, status={}",
                merchantId, view, storeId, status);

        // Cap page size to max 100
        if (pageable.getPageSize() > 100) {
            pageable = PageRequest.of(pageable.getPageNumber(), 100, pageable.getSort());
        }

        Page<OrderSummaryResponse> response = orderService.getOrders(
                merchantId, view, storeId, status, paymentMethod, customerId, fromTime, toTime, keyword, pageable);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{orderId}")
    public ResponseEntity<OrderResponse> getOrderById(@PathVariable UUID orderId) {
        String merchantId = actorContextProvider.current().merchantId();
        log.info("Nhận yêu cầu lấy chi tiết đơn hàng {} từ merchant: {}", orderId, merchantId);

        OrderResponse response = orderService.getOrderByIdAndMerchantId(orderId, merchantId);
        return ResponseEntity.ok(response);
    }

    @PostMapping({ "/{orderId}/confirm-direct", "/{orderId}/confirm-direct-payment" })
    public ResponseEntity<OrderResponse> confirmDirectPayment(
            @PathVariable UUID orderId,
            @Valid @RequestBody ConfirmDirectPaymentRequest request) {
        String merchantId = actorContextProvider.current().merchantId();
        log.info("Nhận yêu cầu chốt đơn trực tiếp {} từ merchant: {}", orderId, merchantId);

        OrderResponse response = orderService.confirmDirectPayment(orderId, request, merchantId);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{orderId}/cancel")
    public ResponseEntity<OrderResponse> cancelOrder(
            @PathVariable UUID orderId,
            @RequestBody(required = false) com.posadvance.platform.order.internal.dto.request.CancelOrderRequest request) {
        String merchantId = actorContextProvider.current().merchantId();
        log.info("Nhận yêu cầu hủy đơn hàng {} từ merchant: {}", orderId, merchantId);

        OrderResponse response = orderService.cancelOrder(orderId, request, merchantId);
        return ResponseEntity.ok(response);
    }
}
