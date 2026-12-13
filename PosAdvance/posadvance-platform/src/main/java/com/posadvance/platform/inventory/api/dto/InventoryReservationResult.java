package com.posadvance.platform.inventory.api.dto;

/**
 * Public result of an inventory reservation / deduction operation.
 */
public record InventoryReservationResult(
        boolean success,
        String reservationId,
        String message
) {
    public static InventoryReservationResult reserved(String reservationId) {
        return new InventoryReservationResult(true, reservationId, "SUCCESS");
    }

    public static InventoryReservationResult failed(String reason) {
        return new InventoryReservationResult(false, null, reason);
    }
}
