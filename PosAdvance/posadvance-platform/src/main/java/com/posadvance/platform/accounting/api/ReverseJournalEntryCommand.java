package com.posadvance.platform.accounting.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.UUID;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReverseJournalEntryCommand {
    @NotBlank
    private String merchantId;
    
    @NotNull
    private UUID originalEntryId;
    
    @NotBlank
    private String reversalReason;
    
    @NotNull
    private LocalDate reversalPostingDate;
    
    private String actorId;
}
