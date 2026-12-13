package com.posadvance.platform.authorization.api.dto.grant;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateSharingGrantRequest {

    @NotBlank(message = "resourceType không được để trống")
    private String resourceType; // CATEGORY, PRODUCT, PRICEBOOK

    @NotBlank(message = "resourceId không được để trống")
    private String resourceId;

    @NotBlank(message = "targetScope không được để trống")
    private String targetScope; // ALL, MERCHANT, STORE

    private String targetId;

    @NotBlank(message = "allowedActions không được để trống")
    private String allowedActions; // e.g. "DISCOVER,VIEW,ADOPT,SUBSCRIBE_SYNC"

    private LocalDateTime validUntil;
}
