package com.posadvance.platform.group.internal.controller;

import com.posadvance.platform.group.api.GroupSummary;
import com.posadvance.platform.group.internal.dto.GroupProfileRequest;
import com.posadvance.platform.group.internal.service.GroupProfileService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/groups")
@RequiredArgsConstructor
public class GroupProfileController {
    private final GroupProfileService profiles;
    private final com.posadvance.platform.merchant.api.merchant.MerchantGroupAssignmentApi bindings;

    @org.springframework.web.bind.annotation.PostMapping("/{groupId}/merchants")
    public com.posadvance.platform.merchant.api.dto.MerchantSummaryDto createMerchant(@PathVariable String groupId,
            @Valid @RequestBody com.posadvance.platform.merchant.api.dto.CreateMerchantRequest request) {
        return bindings.createChildMerchant(groupId, request);
    }

    @GetMapping
    public java.util.List<GroupSummary> directory() {
        return profiles.directory();
    }

    @GetMapping("/{groupId}/merchants")
    public org.springframework.data.domain.Page<com.posadvance.platform.merchant.api.dto.MerchantSummaryDto> merchants(
            @PathVariable String groupId,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "0") int page,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "20") int size) {
        return profiles.childMerchants(groupId,
                org.springframework.data.domain.PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 100)));
    }

    @GetMapping("/{groupId}")
    public GroupSummary detail(@PathVariable String groupId) {
        return profiles.detail(groupId);
    }

    @PatchMapping("/{groupId}")
    public GroupSummary update(@PathVariable String groupId, @Valid @RequestBody GroupProfileRequest request) {
        return profiles.update(groupId, request);
    }
}
