package com.posadvance.platform.group.internal.controller;

import com.posadvance.platform.group.internal.service.GroupStatusService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
class GroupStatusController {
    private final GroupStatusService statuses;

    record Change(@NotNull @Pattern(regexp = "ACTIVE|INACTIVE") String status, @NotNull @PositiveOrZero Long version,
                  @NotBlank @Size(max = 1000) String reason) {}

    @GetMapping("/api/v1/groups/{id}/status")
    public GroupStatusService.Status ownerStatus(@PathVariable String id) {
        return statuses.status(id, null);
    }

    @GetMapping("/api/v1/admin/platform/groups/{id}/status")
    public GroupStatusService.Status managerStatus(@PathVariable String id, @RequestHeader("X-Admin-Scope") String scope,
            @RequestHeader("X-System-Membership-Id") UUID actor) {
        requireSystemScope(scope);
        return statuses.status(id, actor);
    }

    @PatchMapping("/api/v1/groups/{id}/status")
    public GroupStatusService.Status owner(@PathVariable String id, @RequestBody @Valid Change request) {
        return statuses.change(id, request.status(), request.version(), request.reason().trim(), null);
    }

    @PatchMapping("/api/v1/admin/platform/groups/{id}/status")
    public GroupStatusService.Status manager(@PathVariable String id, @RequestHeader("X-Admin-Scope") String scope,
            @RequestHeader("X-System-Membership-Id") UUID actor,
            @RequestBody @Valid Change request) {
        requireSystemScope(scope);
        return statuses.change(id, request.status(), request.version(), request.reason().trim(), actor);
    }

    @GetMapping("/api/v1/admin/platform/groups/{id}/sales-access")
    public GroupStatusService.Status salesAccess(@PathVariable String id, @RequestHeader("X-Admin-Scope") String scope,
            @RequestHeader("X-System-Membership-Id") UUID actor) {
        requireSystemScope(scope);
        return statuses.salesAuthority(id, actor);
    }
    private static void requireSystemScope(String scope) {
        if (!"SYSTEM".equals(scope)) throw new com.posadvance.platform.common.exception.BusinessException(
                "GROUP_STATUS_ACCESS_DENIED", org.springframework.http.HttpStatus.FORBIDDEN);
    }
}
