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
        long pendingCount = orderRepository.countByMerchantIdAndStatus(merchantId, OrderStatus.PENDING);
        long failedCount = orderRepository.countByMerchantIdAndStatus(merchantId, OrderStatus.FAILED);
        LocalDateTime startOfMonth = YearMonth.now().atDay(1).atStartOfDay();
        BigDecimal maxTotal = orderRepository.findMaxTotalAmountInMonth(merchantId, startOfMonth);
        return buildDashboard(recentOrderEntities, pendingCount, failedCount, maxTotal);
    }

    /** Tổng hợp Dashboard giới hạn trong đúng Store của nhân viên vận hành. */
    @Transactional(readOnly = true)
    public DashboardResponse getStoreDashboardData(String merchantId, String storeId) {
        log.info("Tổng hợp dữ liệu Dashboard cho merchantId={}, storeId={}", merchantId, storeId);
        List<Order> recentOrderEntities = orderRepository.findTop5ByMerchantIdAndStoreIdOrderByCreatedAtDesc(
                merchantId, storeId, PageRequest.of(0, 5));
        long pendingCount = orderRepository.countByMerchantIdAndStoreIdAndStatus(merchantId, storeId, OrderStatus.PENDING);
        long failedCount = orderRepository.countByMerchantIdAndStoreIdAndStatus(merchantId, storeId, OrderStatus.FAILED);
        LocalDateTime startOfMonth = YearMonth.now().atDay(1).atStartOfDay();
        BigDecimal maxTotal = orderRepository.findMaxTotalAmountInMonthByStore(merchantId, storeId, startOfMonth);
        return buildDashboard(recentOrderEntities, pendingCount, failedCount, maxTotal);
    }

    private DashboardResponse buildDashboard(
            List<Order> recentOrderEntities, long pendingCount, long failedCount, BigDecimal maxTotal) {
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

        return DashboardResponse.builder()
                .recentOrders(recentOrders)
                .pendingCount(pendingCount)
                .failedCount(failedCount)
                .maxTotalAmountInMonth(maxTotal != null ? maxTotal : BigDecimal.ZERO)
                .build();
    }
}
