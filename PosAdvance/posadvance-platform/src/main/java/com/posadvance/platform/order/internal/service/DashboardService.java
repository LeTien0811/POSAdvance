package com.posadvance.platform.order.internal.service;

import com.posadvance.platform.order.internal.dto.response.DashboardResponse;
import com.posadvance.platform.order.internal.dto.response.OrderResponse;
import com.posadvance.platform.order.internal.entity.Order;
import com.posadvance.platform.order.internal.enums.OrderStatus;
import com.posadvance.platform.order.internal.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class DashboardService {

    private final OrderRepository orderRepository;

    @Transactional(readOnly = true)
    public DashboardResponse getDashboardData(String merchantId) {
        log.info("Tổng hợp dữ liệu Dashboard cho merchantId={}", merchantId);

        List<Order> recentOrderEntities = orderRepository.findTop5ByMerchantIdOrderByCreatedAtDesc(merchantId, PageRequest.of(0, 5));
        List<OrderResponse> recentOrders = recentOrderEntities.stream()
                .map(order -> OrderResponse.builder()
                        .id(order.getId())
                        .storeId(order.getStoreId())
                        .orderCode(order.getOrderCode())
                        .totalAmount(order.getTotalAmount())
                        .paymentMethod(order.getPaymentMethod() != null ? order.getPaymentMethod().name() : null)
                        .status(order.getStatus().name())
                        .createdAt(order.getCreatedAt())
                        .qrCodeUrl(order.getQrUrl())
                        .build())
                .collect(Collectors.toList());

        long pendingCount = orderRepository.countByMerchantIdAndStatus(merchantId, OrderStatus.PENDING);
        long failedCount = orderRepository.countByMerchantIdAndStatus(merchantId, OrderStatus.FAILED);

        LocalDateTime startOfMonth = YearMonth.now().atDay(1).atStartOfDay();
        BigDecimal maxTotal = orderRepository.findMaxTotalAmountInMonth(merchantId, startOfMonth);

        return DashboardResponse.builder()
                .recentOrders(recentOrders)
                .pendingCount(pendingCount)
                .failedCount(failedCount)
                .maxTotalAmountInMonth(maxTotal != null ? maxTotal : BigDecimal.ZERO)
                .build();
    }
}
