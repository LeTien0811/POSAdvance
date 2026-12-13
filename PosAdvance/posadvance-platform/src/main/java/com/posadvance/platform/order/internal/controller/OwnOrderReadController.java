package com.posadvance.platform.order.internal.controller;

import com.posadvance.platform.order.internal.dto.response.OrderReceiptResponse;
import com.posadvance.platform.order.internal.dto.response.OwnOrderPaymentStatusResponse;
import com.posadvance.platform.order.internal.service.OwnOrderReadService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/orders")
public class OwnOrderReadController {
    private final OwnOrderReadService orders;

    @GetMapping("/{orderId}/own-payment-status")
    public ResponseEntity<OwnOrderPaymentStatusResponse> status(@PathVariable UUID orderId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(orders.status(orderId));
    }

    @GetMapping("/{orderId}/own-receipt")
    public ResponseEntity<OrderReceiptResponse> receipt(@PathVariable UUID orderId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(orders.receipt(orderId));
    }
}
