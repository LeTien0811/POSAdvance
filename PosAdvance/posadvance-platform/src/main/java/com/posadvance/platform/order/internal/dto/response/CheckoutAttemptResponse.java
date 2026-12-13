package com.posadvance.platform.order.internal.dto.response;

import java.util.UUID;

/** Read-only reconciliation; does not reclaim a lease or change checkout policy. */
public record CheckoutAttemptResponse(String status, UUID orderId, boolean canDiscard) {}
