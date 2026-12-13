package com.posadvance.platform.finance.api;

import com.posadvance.platform.finance.api.dto.CreatePaymentCommand;
import com.posadvance.platform.finance.api.dto.PaymentLinkResult;

/**
 * Public Contract for Payment Initialization (PayOS / VietQR / Cash).
 * Resolves the previous circular dependency: Order calls PaymentInitializationApi,
 * and Finance publishes PaymentCompletedEvent back.
 */
public interface PaymentInitializationApi {

    /**
     * Create PayOS payment link or process cash transaction.
     */
    PaymentLinkResult createPaymentLink(CreatePaymentCommand command);
}
