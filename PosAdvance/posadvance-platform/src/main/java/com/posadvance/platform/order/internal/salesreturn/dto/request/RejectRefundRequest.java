package com.posadvance.platform.order.internal.salesreturn.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RejectRefundRequest {

    @NotBlank(message = "rejectionReason không được để trống")
    private String rejectionReason;
}
