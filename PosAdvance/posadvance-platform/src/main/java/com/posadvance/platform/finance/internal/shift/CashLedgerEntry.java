package com.posadvance.platform.finance.internal.shift;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record CashLedgerEntry(UUID id, UUID shiftId, String kind,
        @com.fasterxml.jackson.databind.annotation.JsonSerialize(using=com.fasterxml.jackson.databind.ser.std.ToStringSerializer.class) BigDecimal amount,
        String currencyCode, String giverId, String recipientId, String actorMembershipId, Instant confirmedAt,
        UUID refundTransactionId, String sourceKey, String note) { }
