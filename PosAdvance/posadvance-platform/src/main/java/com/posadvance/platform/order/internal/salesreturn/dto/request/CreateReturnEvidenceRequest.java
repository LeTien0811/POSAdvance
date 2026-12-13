package com.posadvance.platform.order.internal.salesreturn.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateReturnEvidenceRequest {

    private UUID orderItemId;

    @NotBlank(message = "evidenceType không được để trống")
    private String evidenceType;

    @NotBlank(message = "fileUrl không được để trống")
    private String fileUrl;
}
