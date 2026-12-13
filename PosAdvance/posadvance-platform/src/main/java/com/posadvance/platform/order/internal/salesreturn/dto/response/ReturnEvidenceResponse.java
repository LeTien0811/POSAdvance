package com.posadvance.platform.order.internal.salesreturn.dto.response;

import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReturnEvidenceResponse {

    private UUID id;
    private UUID returnCaseId;
    private UUID returnCaseItemId;
    private String evidenceType;
    private String fileUrl;
    private String storageKey;
    private Long fileSize;
    private String contentType;
    private String fileHash;
    private String uploadedBy;
    private LocalDateTime uploadedAt;
}
