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
public class PreliminaryInspectionRequest {

    @NotNull(message = "condition không được để trống")
    private ItemCondition condition;

    @NotNull(message = "faultType không được để trống")
    private FaultAttribution faultType;

    private String notes;
    private ReturnDisposition suggestedDisposition;

    private java.time.LocalDateTime customerReportedAt;

}
