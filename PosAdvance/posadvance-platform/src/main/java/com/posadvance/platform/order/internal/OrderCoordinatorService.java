package com.posadvance.platform.order.internal;

import com.posadvance.platform.order.api.OrderApi;
import com.posadvance.platform.order.api.dto.OrderSummaryDto;
import com.posadvance.platform.order.internal.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * Public OrderApi implementation delegating to internal OrderService.
 * Strictly adheres to modular monolith boundary rules.
 */
@Service
@RequiredArgsConstructor
public class OrderCoordinatorService implements OrderApi {

    private final OrderService orderService;

    @Override
    public Optional<OrderSummaryDto> getOrder(String orderId) {
        return orderService.getOrder(orderId);
    }

    @Override
    public Map<String, OrderSummaryDto> getOrdersByIds(Collection<String> orderIds) {
        return orderService.getOrdersByIds(orderIds);
    }

    @Override
    public java.util.List<OrderSummaryDto> findRecentPaidOrdersByStoreIds(Collection<String> storeIds, int limit) {
        return orderService.findRecentPaidOrdersByStoreIds(storeIds, limit);
    }
}
