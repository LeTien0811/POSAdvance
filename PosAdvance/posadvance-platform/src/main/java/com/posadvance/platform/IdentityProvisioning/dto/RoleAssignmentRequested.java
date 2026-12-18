package com.posadvance.platform.IdentityProvisioning.dto;

import java.util.Date;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RoleAssignmentRequested {
    public static final int EVENT_VERSION = 1;

    @NotBlank(message = "event id is required")
    private String eventId;

    @NotBlank(message = "event type is required")
    private String eventType;

    @NotNull(message = "event version is required")
    private int eventVersion;

    private Date occurredAt;

    @NotBlank(message = "source is required")
    private String source;

    @NotBlank(message = "correlation id is required")
    private String correlationId;

    @NotNull(message = "data is required")
    private RoleAssignmentData data;
}
