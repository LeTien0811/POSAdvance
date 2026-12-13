package com.posadvance.platform.inventory.internal;

import com.posadvance.platform.inventory.api.InventoryReservationApi;
import com.posadvance.platform.inventory.api.dto.InventoryReservationResult;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductItemRequest;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductRequest;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductResponse;
import com.posadvance.platform.inventory.api.dto.PosSaleRevertRequest;
import com.posadvance.platform.inventory.api.dto.StockDeductCommand;
import com.posadvance.platform.inventory.internal.inventory.service.PosInventoryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Internal implementation of InventoryReservationApi.
 * Encapsulated within inventory.internal package.
 */
@Slf4j
@Service
@RequiredArgsConstructor
class InventoryReservationServiceImpl implements InventoryReservationApi {

    private final PosInventoryService posInventoryService;

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public PosSaleDeductResponse deductForSale(PosSaleDeductRequest request) {
        return posInventoryService.deductForSale(request);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public PosSaleDeductResponse revertSale(PosSaleRevertRequest request) {
        return posInventoryService.revertSale(request);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public InventoryReservationResult deductForSale(List<StockDeductCommand> items) {
        if (items == null || items.isEmpty()) {
            return InventoryReservationResult.failed("EMPTY_ITEMS");
        }

        String orderId = UUID.randomUUID().toString();
        String storeId = items.get(0).storeId();
        String idempotencyKey = "ORDER_DEDUCT_" + orderId;

        List<PosSaleDeductItemRequest> deductItems = items.stream()
                .map(i -> PosSaleDeductItemRequest.builder()
                        .merchantProductId(i.productId())
                        .quantity(i.quantity())
                        .build())
                .toList();

        PosSaleDeductRequest request = PosSaleDeductRequest.builder()
                .orderId(orderId)
                .storeId(storeId)
                .idempotencyKey(idempotencyKey)
                .items(deductItems)
                .build();

        PosSaleDeductResponse response = posInventoryService.deductForSale(request);
        if ("SUCCESS".equalsIgnoreCase(response.getStatus()) || "BYPASS_UNTRACKED".equalsIgnoreCase(response.getStatus()) || "IDEMPOTENT_SKIPPED".equalsIgnoreCase(response.getStatus())) {
            return InventoryReservationResult.reserved(orderId);
        }
        return InventoryReservationResult.failed(response.getMessage());
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void revertSale(String reservationId) {
        if (reservationId == null || reservationId.isBlank()) {
            return;
        }
        log.info("Reverting reservation for ID: {}", reservationId);
        posInventoryService.revertSale(PosSaleRevertRequest.builder()
                .orderId(reservationId)
                .reason("Revert order reservation")
                .idempotencyKey("REVERT_" + reservationId)
                .build());
    }
}
