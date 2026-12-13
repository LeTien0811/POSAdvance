package com.posadvance.platform.price.api.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;



public final class PriceAdoptionContracts {
    private PriceAdoptionContracts() {}

    public enum Mode { COPY_ONLY, AUTO_SYNC, APPROVAL_REQUIRED }
    public enum State { COPIED, SUBSCRIBED, STOPPED }

    public record AdoptRequest(@NotBlank String sourceStoreId,@NotBlank String sourcePriceId,
        @NotBlank String merchantProductId,@NotBlank String grantId,@NotNull Mode mode,
        @NotNull @PositiveOrZero Long expectedSourceVersion) {}
    public record SyncRequest(@NotNull @PositiveOrZero Long expectedVersion,
        @NotNull @PositiveOrZero Long expectedSourceVersion) {}
    public record StopRequest(@NotNull @PositiveOrZero Long expectedVersion) {}
    public record Snapshot(String id,String merchantProductId,String sourceStoreId,String targetStoreId,
        Mode mode,State state,String localPriceId,Long lastSourceVersion,
        Long lastLocalVersion,Long version,String stopReason,Instant updatedAt) {}
    public record Preview(String adoptionId,Long adoptionVersion,Long sourceVersion,
        BigDecimal sourceAmount,BigDecimal localAmount,String currencyCode,boolean changed) {}
}
