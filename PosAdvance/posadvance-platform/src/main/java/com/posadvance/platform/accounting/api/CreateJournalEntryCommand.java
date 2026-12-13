package com.posadvance.platform.accounting.api;

import com.posadvance.platform.accounting.internal.enums.JournalEntryType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateJournalEntryCommand {
    @NotBlank
    private String merchantId;
    
    private String storeId;
    
    private LocalDate entryDate;
    
    @NotNull
    private LocalDate postingDate;
    
    private JournalEntryType entryType;
    
    private String businessPostingKey;
    private String sourceModule;
    private String sourceDocumentType;
    private String sourceDocumentId;
    private String sourceEventId;
    private String correlationId;
    private String description;
    private String actorId;
    
    @NotEmpty
    @Valid
    private List<CreateJournalLineCommand> lines;

    public String getMerchantId() { return merchantId; }
    public String getStoreId() { return storeId; }
    public LocalDate getEntryDate() { return entryDate; }
    public LocalDate getPostingDate() { return postingDate; }
    public JournalEntryType getEntryType() { return entryType; }
    public String getBusinessPostingKey() { return businessPostingKey; }
    public String getSourceModule() { return sourceModule; }
    public String getSourceDocumentType() { return sourceDocumentType; }
    public String getSourceDocumentId() { return sourceDocumentId; }
    public String getSourceEventId() { return sourceEventId; }
    public String getCorrelationId() { return correlationId; }
    public String getDescription() { return description; }
    public String getActorId() { return actorId; }
    public List<CreateJournalLineCommand> getLines() { return lines; }
}
