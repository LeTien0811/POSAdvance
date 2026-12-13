package com.posadvance.platform.accounting.api.tax;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;

/** Null effectiveFrom means immediate, determined under the Merchant lock, never a client clock. */
public record TaxDecisionRequest(@NotNull TaxDecisionAction action,@NotBlank @Size(max=64) String profileVersionId,
        @Size(max=64) String replacesVersionId,Instant effectiveFrom,Instant effectiveTo,
        boolean ownerSelfApprovalConfirmed,@NotBlank @Size(max=1000) String reason,
        @NotBlank @Size(max=4000) String evidence,@Size(max=2000) String legalReference,
        @NotNull UUID correlationId,@NotNull @Min(0) Long expectedGuardRevision) { }
