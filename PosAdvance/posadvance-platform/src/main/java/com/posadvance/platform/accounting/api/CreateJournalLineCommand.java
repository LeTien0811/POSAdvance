package com.posadvance.platform.accounting.api;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateJournalLineCommand {
    private UUID accountId;
    private String accountCode;
    
    @NotNull
    private BigDecimal debitAmount;
    
    @NotNull
    private BigDecimal creditAmount;
    
    private String description;
    private String partnerId;

    public UUID getAccountId() { return accountId; }
    public String getAccountCode() { return accountCode; }
    public BigDecimal getDebitAmount() { return debitAmount; }
    public BigDecimal getCreditAmount() { return creditAmount; }
    public String getDescription() { return description; }
    public String getPartnerId() { return partnerId; }
}
