package com.posadvance.platform.group.internal.dto;

import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import jakarta.validation.constraints.NotNull;

public record CapabilitySelectionRequest(@NotNull Boolean selected) {}
