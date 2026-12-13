package com.posadvance.platform.order.internal.controller;

import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.order.internal.dto.response.OrderReceiptResponse;
import com.posadvance.platform.order.internal.service.OrderReceiptService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/orders")
public class OrderReceiptController {
    private final OrderReceiptService receipts;
    private final CurrentActorContextProvider actors;

    @GetMapping("/{orderId}/receipt")
    public ResponseEntity<OrderReceiptResponse> read(@PathVariable UUID orderId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(receipts.read(orderId, actors.current().merchantId()));
    }
}
