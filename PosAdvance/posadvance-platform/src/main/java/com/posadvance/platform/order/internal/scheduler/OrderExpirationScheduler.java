package com.posadvance.platform.order.internal.scheduler;

import com.posadvance.platform.inventory.api.InventoryReservationApi;
import com.posadvance.platform.order.internal.entity.Order;
import com.posadvance.platform.order.internal.enums.OrderStatus;
import com.posadvance.platform.order.internal.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderExpirationScheduler {

    private final OrderRepository orderRepository;
    private final InventoryReservationApi inventoryReservationApi;

    // Intentionally not scheduled: payment finality/coordination is not yet defined.
    // Retain the entry point, but never invoke a REQUIRES_NEW helper through self-invocation.
    public void cleanUpHangingOrders() {
        log.warn("Automatic Order expiration is suspended: authoritative payment safety is unavailable");
    }

    /**
     * Compatibility entry point. Preserve the direct-call transaction and Order lock,
     * but reject unresolved eligible Orders before any compensation/state write.
     * PENDING is not added to automatic processing while payment safety is unresolved.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void expireOrderWithLock(UUID orderId) {
        Order order = orderRepository.findByIdWithLock(orderId).orElse(null);
        if (order == null) {
            log.warn("Không tìm thấy đơn hàng khi expire: ID={}", orderId);
            return;
        }

        // BẢO VỆ CHUYỂN TRẠNG THÁI: Chỉ cho phép chuyển sang EXPIRED nếu đơn vẫn đang
        // PENDING_PAYMENT hoặc AWAITING_PAYMENT
        if (order.getStatus() != OrderStatus.AWAITING_PAYMENT && order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            log.info(
                    "Đơn hàng {} hiện ở trạng thái {} (không phải PENDING_PAYMENT / AWAITING_PAYMENT). Bỏ qua hoàn kho để tránh sai lệch tồn kho.",
                    orderId, order.getStatus());
            return;
        }

        throw new com.posadvance.platform.common.exception.BusinessException(
                "PAYMENT_SAFETY_UNVERIFIED: Expiration requires authoritative Finance finality and payment coordination",
                org.springframework.http.HttpStatus.CONFLICT);
    }
}
