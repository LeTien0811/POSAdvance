package com.posadvance.platform.inventory.internal.stock.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StoreLotPriorityRequest {

    @NotBlank(message = "storeId không được để trống")
    private String storeId;

    @NotBlank(message = "merchantProductId không được để trống")
    private String merchantProductId;

    @NotBlank(message = "lotId không được để trống")
    private String lotId;

    @NotNull(message = "priorityRank không được để trống")
    private Integer priorityRank;

    @Builder.Default
    private Boolean isActive = true;

    private String reason;
}
