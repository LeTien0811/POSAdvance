package com.posadvance.platform.order.internal.service.checkout;
import java.util.UUID;
/** Wake-up only; durable retry intent is Order.inventoryFulfillmentStatus. */
public record ReservationFulfillmentRequested(UUID orderId) {}
