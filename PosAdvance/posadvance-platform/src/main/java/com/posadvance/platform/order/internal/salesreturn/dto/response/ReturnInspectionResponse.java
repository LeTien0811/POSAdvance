package com.posadvance.platform.order.internal.salesreturn.dto.response;

import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReturnInspectionResponse {

    private UUID id;
    private boolean preliminary;
    private String condition;
    private String faultType;
    private String inspectorMembershipId;
    private String notes;
    private String suggestedDisposition;

    private LocalDateTime inspectedAt;
    private LocalDateTime customerReportedAt;
}
