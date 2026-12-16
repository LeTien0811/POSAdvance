package com.posadvance.platform.order.internal.service;

import com.posadvance.platform.order.api.DebtOrderCloseApi;
import com.posadvance.platform.order.internal.enums.OrderStatus;
import com.posadvance.platform.order.internal.enums.PaymentMethod;
import com.posadvance.platform.order.internal.repository.OrderRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** FIN-07: đóng đơn ghi nợ đã trả đủ, cùng transaction với bút toán trả nợ. */
@Service
@RequiredArgsConstructor
@Slf4j
public class DebtOrderCloseService implements DebtOrderCloseApi {
    private final OrderRepository orderRepository;

    @Override
    @Transactional
    public List<UUID> closeFullyRepaidDebtOrders(String merchantId, String customerId, List<UUID> orderIds) {
        List<UUID> closed = new ArrayList<>();
        if (merchantId == null || customerId == null || orderIds == null) return closed;
        for (UUID orderId : orderIds) {
            if (orderId == null) continue;
            var order = orderRepository.findByIdWithLock(orderId).orElse(null);
            if (order == null) continue;
            // Chỉ đóng đúng đơn ghi nợ của Merchant+khách này đang chờ trả.
            if (!merchantId.equals(order.getMerchantId())
                    || !customerId.equals(order.getCustomerId())
                    || order.getPaymentMethod() != PaymentMethod.DEBT
                    || order.getStatus() != OrderStatus.AWAITING_PAYMENT) {
                continue;
            }
            order.setStatus(OrderStatus.PAID);
            orderRepository.saveAndFlush(order);
            closed.add(orderId);
            log.info("Đơn ghi nợ {} đã trả đủ, đóng sang PAID", orderId);
        }
        return closed;
    }
}
