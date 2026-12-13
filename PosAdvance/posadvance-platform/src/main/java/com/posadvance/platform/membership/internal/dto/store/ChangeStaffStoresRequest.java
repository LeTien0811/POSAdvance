package com.posadvance.platform.membership.internal.dto.store;
import jakarta.validation.constraints.*;
import java.util.Set;
public record ChangeStaffStoresRequest(@NotNull @Size(max=100) Set<@NotBlank String> storeIds,@NotNull Long version,@NotBlank @Size(max=1000) String reason) {}
