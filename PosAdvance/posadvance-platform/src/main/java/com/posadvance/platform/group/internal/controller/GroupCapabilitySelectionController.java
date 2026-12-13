package com.posadvance.platform.group.internal.controller;

import com.posadvance.platform.group.internal.dto.CapabilitySelectionRequest;
import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import com.posadvance.platform.group.internal.service.GroupCapabilitySelectionService;
import com.posadvance.platform.group.internal.service.GroupCapabilitySelectionService.View;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/groups/{groupId}/capability-selection")
@RequiredArgsConstructor
public class GroupCapabilitySelectionController {
    private final GroupCapabilitySelectionService selections;

    @GetMapping
    public View read(@PathVariable String groupId) {
        return selections.read(groupId);
    }

    @PutMapping("/{capability}/configuration")
    public View configure(@PathVariable String groupId, @PathVariable Capability capability,
            @RequestBody @Valid CapabilityConfigurationRequest request) {
        return selections.configure(groupId, capability, request.enabled());
    }

    public record CapabilityConfigurationRequest(@jakarta.validation.constraints.NotNull Boolean enabled) {}

    @PutMapping("/{capability}")
    public View update(@PathVariable String groupId, @PathVariable Capability capability,
            @RequestBody @Valid CapabilitySelectionRequest request) {
        return selections.update(groupId, capability, request.selected());
    }
}
