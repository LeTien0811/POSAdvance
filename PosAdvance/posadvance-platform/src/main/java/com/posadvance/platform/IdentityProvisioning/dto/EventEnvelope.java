package com.posadvance.platform.IdentityProvisioning.dto;

import java.time.LocalDateTime;

import lombok.Data;

@Data
public class EventEnvelope {
    private String eventId;
    private String sourceService;
    private String aggregateType;
    private String aggregateId;
    private Long aggregateVersion;
    private String eventType;
    private Integer eventVersion;
    private Integer schemaVersion;
    private LocalDateTime occurredAt;
    private String traceId;

    // Lưu ý: Payload ở đây nhận dưới dạng String thô (chứa chuỗi JSON của
    // RoleAssignmentRequested)
    private String payload;
}
