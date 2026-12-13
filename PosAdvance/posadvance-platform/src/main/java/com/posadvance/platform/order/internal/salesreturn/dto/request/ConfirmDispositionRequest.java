package com.posadvance.platform.order.internal.salesreturn.dto.request;

import com.posadvance.platform.order.internal.salesreturn.enums.FaultAttribution;
import com.posadvance.platform.order.internal.salesreturn.enums.ItemCondition;
import com.posadvance.platform.order.internal.salesreturn.enums.ReturnDisposition;
import jakarta.validation.constraints.NotNull;
import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ConfirmDispositionRequest {

    @NotNull(message = "disposition không được để trống")
    private ReturnDisposition disposition;

    private ItemCondition condition;
    private FaultAttribution faultType;
    private String notes;
}
