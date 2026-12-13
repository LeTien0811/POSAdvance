package com.posadvance.platform.authorization.api.dto.decision;

import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ResourceDescriptorDto {
    private String resourceType;
    private String resourceId;
    private String name;
    private String ownerScope;
    private String ownerId;
    private String sharingStatus;
    private boolean canAdopt;
    private boolean canView;
    private boolean canSubscribeSync;
}
