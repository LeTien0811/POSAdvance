package com.posadvance.platform.accounting.api.tax;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

/** Opaque reference, never proof of tax approval. Digest must bind the server quote's full execution inputs. */
public record TaxCheckoutReference(@NotNull UUID quoteId,
        @NotNull @Pattern(regexp = "[0-9a-f]{64}") String executionFingerprint) { }
