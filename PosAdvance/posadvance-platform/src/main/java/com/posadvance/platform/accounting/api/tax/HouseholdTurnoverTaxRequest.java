package com.posadvance.platform.accounting.api.tax;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;

/** Authorized scenario calculation, not a filing or evidence of source transaction eligibility. */
public record HouseholdTurnoverTaxRequest(@NotBlank String storeId, @NotNull Instant taxPointAt,
        @NotBlank @Pattern(regexp="[A-Z]{3}") String currencyCode,
        @NotEmpty @Size(max=1000) List<@Valid HouseholdTurnoverLineRequest> activities) { }
