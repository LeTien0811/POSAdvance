package com.posadvance.platform.order.api;

import com.posadvance.platform.order.api.dto.OrderSummaryDto;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * Public Contract for Order operations accessible by external callers or Analytics module.
 */
public interface OrderApi {

    /**
     * Retrieve order details by order ID.
     */
    Optional<OrderSummaryDto> getOrder(String orderId);

    /**
     * Batch retrieve order summaries by order IDs.
     */
    Map<String, OrderSummaryDto> getOrdersByIds(Collection<String> orderIds);

    /**
     * Retrieve recent paid orders for reconciliation audit.
     */
    java.util.List<OrderSummaryDto> findRecentPaidOrdersByStoreIds(Collection<String> storeIds, int limit);
}
