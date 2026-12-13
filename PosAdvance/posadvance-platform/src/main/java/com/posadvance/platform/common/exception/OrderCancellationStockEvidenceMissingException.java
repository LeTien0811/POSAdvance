package com.posadvance.platform.common.exception;

/**
 * Thrown when an unpaid order cannot be cancelled because it lacks line items evidence
 * necessary to safely revert deducted inventory balances.
 * Extends IllegalStateException for backward compatibility while providing a deterministic
 * domain error code for HTTP API error mapping.
 */
public class OrderCancellationStockEvidenceMissingException extends IllegalStateException {

    public static final String ERROR_CODE = "ORDER_CANCELLATION_STOCK_EVIDENCE_MISSING";
    private static final String DEFAULT_MESSAGE = "Không thể hủy đơn hàng thiếu bằng chứng dòng sản phẩm để hoàn kho";

    public OrderCancellationStockEvidenceMissingException() {
        super(DEFAULT_MESSAGE);
    }

    public OrderCancellationStockEvidenceMissingException(String message) {
        super(message);
    }
}
