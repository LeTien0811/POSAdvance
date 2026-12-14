package com.posadvance.platform.merchant.internal.dto;

import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;

public record GroupSetupWizardRequest(
        @NotBlank @Size(max = 255) String groupName,
        @NotBlank @Size(max = 64) String groupTimeZoneId,
        @NotEmpty Set<@NotNull Capability> selected,
        @NotNull @Valid GroupOrganizationSetupRequest organization) {

    /** Constructor tương thích ngược với caller/test truyền SetupWizardRequest. */
    public GroupSetupWizardRequest(
            String groupName,
            String groupTimeZoneId,
            Set<Capability> selected,
            SetupWizardRequest legacyOrganization) {
        this(groupName, groupTimeZoneId, selected, GroupOrganizationSetupRequest.fromLegacy(legacyOrganization));
    }
}
