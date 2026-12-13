package com.posadvance.platform.finance.internal.shift;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;

public record CashShiftView(UUID id, String merchantId, String storeId, String cashierId,
        @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) LocalDate businessDate,
        String zoneId,
        @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) Instant periodStart,
        @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) Instant periodEnd,
        String status, long revision, List<Receipt> transactions, String evidenceHash,
        @com.fasterxml.jackson.databind.annotation.JsonSerialize(using = com.fasterxml.jackson.databind.ser.std.ToStringSerializer.class) @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) BigDecimal expected,
        @com.fasterxml.jackson.databind.annotation.JsonSerialize(using = com.fasterxml.jackson.databind.ser.std.ToStringSerializer.class) @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) BigDecimal counted,
        @com.fasterxml.jackson.databind.annotation.JsonSerialize(using = com.fasterxml.jackson.databind.ser.std.ToStringSerializer.class) @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) BigDecimal variance,
        String countReason,
        @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) Instant openedAt,
        @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) Instant closedAt,
        UUID closeKey, CashPosition cashPosition) {
    public CashShiftView(UUID id,String merchantId,String storeId,String cashierId,LocalDate businessDate,String zoneId,Instant periodStart,Instant periodEnd,String status,long revision,List<Receipt> transactions,String evidenceHash,BigDecimal expected,BigDecimal counted,BigDecimal variance,String countReason,Instant openedAt,Instant closedAt,UUID closeKey) {
        this(id,merchantId,storeId,cashierId,businessDate,zoneId,periodStart,periodEnd,status,revision,transactions,evidenceHash,expected,counted,variance,countReason,openedAt,closedAt,closeKey,null);
    }
    @com.fasterxml.jackson.annotation.JsonProperty
    public String currencyCode() {
        if(cashPosition!=null) return cashPosition.currencyCode();
        return transactions.stream().map(Receipt::currencyCode).filter(java.util.Objects::nonNull).distinct()
                .count() == 1 ? transactions.getFirst().currencyCode() : null;
    }

    public record Receipt(UUID id, UUID paymentId, String orderId,
            @com.fasterxml.jackson.databind.annotation.JsonSerialize(using = com.fasterxml.jackson.databind.ser.std.ToStringSerializer.class) @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) BigDecimal amount,
            @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) Instant occurredAt,
            String currencyCode) {
    }

    public record Review(UUID id, UUID shiftId, String actorId, String decision, String reason, long shiftRevision,
            @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) Instant createdAt) {
    }
}
