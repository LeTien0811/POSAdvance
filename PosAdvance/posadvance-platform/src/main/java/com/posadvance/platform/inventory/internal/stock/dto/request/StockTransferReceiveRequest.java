package com.posadvance.platform.inventory.internal.stock.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.math.BigDecimal;
import java.util.List;

/**
 * Nhan hang dieu chuyen (6A-6b). Bo trong items = nhan toan bo phan con lai.
 * receivedBaseQuantity tinh theo don vi co so cua dong phieu.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockTransferReceiveRequest {

    @Size(max = 64)
    private String clientRequestId;

    @Valid
    private List<Item> items;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Item {
        @NotBlank
        private String transferItemId;

        @NotNull
        @Positive
        private BigDecimal receivedBaseQuantity;
    }
}
