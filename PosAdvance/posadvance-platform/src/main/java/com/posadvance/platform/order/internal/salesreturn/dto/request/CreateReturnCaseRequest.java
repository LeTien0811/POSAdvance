package com.posadvance.platform.order.internal.salesreturn.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.util.List;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateReturnCaseRequest {

    @NotNull(message = "orderId không được để trống")
    private UUID orderId;

    private String reason;

    /** Ma yeu cau idempotent cua client; gui lai cung payload tra cung case. */
    private String clientRequestId;

    private Boolean refundRequested;

    @NotEmpty(message = "Danh sách sản phẩm trả không được để trống")
    @Valid
    private List<CreateReturnItemRequest> items;

    private List<CreateReturnEvidenceRequest> evidences;
}
