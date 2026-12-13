package com.posadvance.platform.accounting.internal.tax.domain;

import com.posadvance.platform.accounting.api.tax.TaxCategory;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Verified product tax classification under statutory catalog classification.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TaxClassification {

    private String classificationCode; // e.g. "TC-BEVERAGE-COFFEE", "TC-FRESH-AGRICULTURE"
    private String classificationName;
    private TaxCategory taxCategory;
    private String hsCode;             // Optional HS Code for customs/VAT
    private String statutoryNotes;
}

