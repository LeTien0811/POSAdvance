package com.posadvance.platform.order.internal.controller;

import com.posadvance.platform.order.internal.dto.response.OrderReceiptResponse;
import com.posadvance.platform.order.internal.dto.response.OrderResponse;
import com.posadvance.platform.order.internal.dto.response.OrderSummaryResponse;
import com.posadvance.platform.order.internal.dto.response.OwnOrderPaymentStatusResponse;
import com.posadvance.platform.order.internal.enums.OrderStatus;
import com.posadvance.platform.order.internal.enums.PaymentMethod;
import com.posadvance.platform.order.internal.service.OwnOrderReadService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/orders")
public class OwnOrderReadController {
    private final OwnOrderReadService orders;

    @GetMapping("/own")
    public ResponseEntity<Page<OrderSummaryResponse>> listOwnOrders(
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) PaymentMethod paymentMethod,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime fromTime,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime toTime,
            @RequestParam(required = false) String keyword,
            @PageableDefault(page = 0, size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        if (pageable.getPageSize() > 100) {
            pageable = PageRequest.of(pageable.getPageNumber(), 100, pageable.getSort());
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(orders.listOwnOrders(status, paymentMethod, fromTime, toTime, keyword, pageable));
    }

    @GetMapping("/{orderId}/own")
    public ResponseEntity<OrderResponse> detail(@PathVariable UUID orderId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(orders.detail(orderId));
    }

    @GetMapping("/{orderId}/own-payment-status")
    public ResponseEntity<OwnOrderPaymentStatusResponse> status(@PathVariable UUID orderId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(orders.status(orderId));
    }

    @GetMapping("/{orderId}/own-receipt")
    public ResponseEntity<OrderReceiptResponse> receipt(@PathVariable UUID orderId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(orders.receipt(orderId));
    }
}
