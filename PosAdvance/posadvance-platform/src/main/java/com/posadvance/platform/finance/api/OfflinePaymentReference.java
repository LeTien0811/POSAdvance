package com.posadvance.platform.finance.api;

import java.util.UUID;

/** Server-owned Finance intent reference for NEW offline CASH orders only.
 * Not a Payment receipt or provider-finality claim. Never backfill legacy orders.
 * Provider initialization must reject this reference even if a caller changes method.
 */
public final class OfflinePaymentReference {
    private static final String PREFIX = "OFFLINE_CASH_V1:";
    private OfflinePaymentReference() {}
    public static String forNewOrder(String orderId) {
        return PREFIX + UUID.fromString(orderId);
    }
    public static boolean matches(String orderId, String reference) {
        if (orderId == null || reference == null) return false;
        try { return forNewOrder(orderId).equals(reference); }
        catch (IllegalArgumentException ex) { return false; }
    }
}
