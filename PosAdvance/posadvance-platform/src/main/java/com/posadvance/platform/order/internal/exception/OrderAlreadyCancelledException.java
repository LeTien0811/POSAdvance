package com.posadvance.platform.order.internal.exception;

import com.posadvance.platform.common.exception.PermanentBusinessConflictException;

/**
 * Exception thrown when an attempt is made to mark an order as PAID, but the order
 * has already transitioned to a terminal state (CANCELLED, EXPIRED, or FAILED).
 * This indicates a LATE_SUCCESS scenario: the customer paid, but too late or after cancellation.
 */
public class OrderAlreadyCancelledException extends PermanentBusinessConflictException {

    public OrderAlreadyCancelledException(String orderId, String currentStatus) {
        super(
                String.format("Không thể chuyển trạng thái sang PAID cho đơn hàng %s vì đơn hàng đã ở trạng thái kết thúc [%s]",
                        orderId, currentStatus),
                "ORDER_ALREADY_CANCELLED",
                orderId,
                currentStatus
        );
    }
}

