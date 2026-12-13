package com.posadvance.platform.authorization.api.dto.grant;

import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SharingGrantResponse {
    private String grantId;
    private String resourceType;
    private String resourceId;
    private String ownerScope;
    private String ownerId;
    private String targetScope;
    private String targetId;
    private String allowedActions;
    private String status;
    private LocalDateTime validFrom;
    private LocalDateTime validUntil;
    private String createdBy;
    private LocalDateTime createdAt;
    private Long version;
}
