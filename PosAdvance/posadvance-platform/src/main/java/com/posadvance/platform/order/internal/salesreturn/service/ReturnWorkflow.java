package com.posadvance.platform.order.internal.salesreturn.service;

import com.posadvance.platform.order.internal.salesreturn.entity.ReturnCase;
import com.posadvance.platform.order.internal.salesreturn.enums.*;
import java.time.LocalDateTime;

final class ReturnWorkflow {
    private ReturnWorkflow() {
    }

    static void refresh(ReturnCase c) {
        boolean stockDone = !c.getItems().isEmpty()
                && c.getItems().stream().allMatch(i -> "RESTOCK_POSTED".equals(i.getDispositionStatus())
                        || "DISPOSAL_POSTED".equals(i.getDispositionStatus()));
        boolean refundDone = c.getRefundStatus() == RefundStatus.NOT_REQUESTED
                || c.getRefundStatus() == RefundStatus.REJECTED || c.getRefundStatus() == RefundStatus.REFUNDED;
        if (stockDone && refundDone) {
            c.setReturnStatus(ReturnStatus.COMPLETED);
            if (c.getCompletedAt() == null)
                c.setCompletedAt(LocalDateTime.now());
        } else {
            c.setCompletedAt(null);
            c.setReturnStatus(c.getRefundStatus() == RefundStatus.PENDING_APPROVAL ? ReturnStatus.PENDING_APPROVAL
                    : ReturnStatus.PROCESSING);
        }
    }

    static boolean frozen(ReturnCase c) {
        return c.getApprovedAt() != null || c.getRejectedBy() != null || c.getActualRefundedAmount().signum() > 0;
    }
}
