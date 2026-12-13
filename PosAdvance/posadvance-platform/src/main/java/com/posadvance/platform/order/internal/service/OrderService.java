package com.posadvance.platform.order.internal.service;

import com.posadvance.platform.order.api.dto.OrderSummaryDto;
import com.posadvance.platform.order.internal.dto.request.ConfirmDirectPaymentRequest;
import com.posadvance.platform.order.internal.dto.request.CreateOrderRequest;
import com.posadvance.platform.order.internal.dto.response.OrderResponse;
import com.posadvance.platform.order.internal.dto.response.OrderSummaryResponse;
import com.posadvance.platform.order.internal.enums.OrderStatus;
import com.posadvance.platform.order.internal.enums.PaymentMethod;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderService {

    OrderResponse createOrder(CreateOrderRequest request, String merchantId);

    com.posadvance.platform.order.internal.dto.response.CheckoutAttemptResponse inspectCheckout(
            CreateOrderRequest request, String merchantId);

    List<OrderResponse> getOrders(String merchantId);

    Page<OrderSummaryResponse> getOrders(
            String merchantId,
            String view,
            String storeId,
            OrderStatus status,
            PaymentMethod paymentMethod,
            String customerId,
            LocalDateTime fromTime,
            LocalDateTime toTime,
            String keyword,
            Pageable pageable);

    OrderResponse confirmDirectPayment(UUID orderId, ConfirmDirectPaymentRequest request, String merchantId);

    OrderResponse cancelOrder(UUID orderId,
            com.posadvance.platform.order.internal.dto.request.CancelOrderRequest request, String merchantId);

    void markOrderPaid(String orderId, String paymentMethod);

    /** Apply Finance evidence under the Order lock after validating target/amount. */
    void markOrderPaidVerified(com.posadvance.platform.finance.api.event.PaymentCompletedEvent event);

    Optional<OrderSummaryDto> getOrder(String orderId);

    Optional<OrderSummaryDto> getOrder(String orderId, String merchantId);

    java.util.Map<String, OrderSummaryDto> getOrdersByIds(java.util.Collection<String> orderIds);

    java.util.List<OrderSummaryDto> findRecentPaidOrdersByStoreIds(java.util.Collection<String> storeIds, int limit);

    OrderResponse getOrderByIdAndMerchantId(UUID orderId, String merchantId);
}
