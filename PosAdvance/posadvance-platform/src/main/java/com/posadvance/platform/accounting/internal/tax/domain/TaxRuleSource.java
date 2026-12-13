package com.posadvance.platform.accounting.internal.tax.domain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Statutory legal source backing a tax rule.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TaxRuleSource {

    private String sourceId;
    private String legalDocumentCode; // e.g. "48/2024/QH15"
    private String documentTitle;      // e.g. "Luật Thuế Giá trị gia tăng số 48/2024/QH15"
    private String issuingAuthority;  // e.g. "Quốc hội"
    private String articleClause;      // e.g. "Điều 9 khoản 1"
    private String verificationEvidence;
    private String verifiedBy;
    private Instant verifiedAt;
}

