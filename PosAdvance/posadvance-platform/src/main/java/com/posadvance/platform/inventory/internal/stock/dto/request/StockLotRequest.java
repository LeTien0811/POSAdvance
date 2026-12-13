package com.posadvance.platform.inventory.internal.stock.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockLotRequest {

    @NotBlank(message = "storeId không được để trống")
    private String storeId;

    @NotBlank(message = "merchantProductId không được để trống")
    private String merchantProductId;

    @NotBlank(message = "lotCode không được để trống")
    private String lotCode;

    private String receiptId;
    private String receiptItemId;
    private String supplierName;

    private LocalDateTime manufacturedAt;
    private LocalDateTime expiryAt;

    @NotNull(message = "initialQty không được để trống")
    @Positive(message = "initialQty phải lớn hơn 0")
    private BigDecimal initialQty;

    @NotNull(message = "unitCost không được để trống")
    @Positive(message = "unitCost phải lớn hơn 0")
    private BigDecimal unitCost;

    @Builder.Default
    private String status = "ACTIVE";
}
