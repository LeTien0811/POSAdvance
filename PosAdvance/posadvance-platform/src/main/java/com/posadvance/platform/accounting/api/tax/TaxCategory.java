package com.posadvance.platform.accounting.api.tax;

/**
 * Categorization of goods and services under Vietnam VAT law (Luật Thuế GTGT
 * 48/2024/QH15).
 */
public enum TaxCategory {
    /**
     * Subject to standard or reduced VAT rates (e.g. 5%, 8%, 10%).
     */
    TAXABLE_RATE,

    /**
     * Subject to 0% VAT rate (Exported goods and services, eligible for input VAT
     * deduction).
     */
    ZERO_RATE,

    /**
     * Non-taxable goods and services under Article 5 of Law 48/2024/QH15
     * (e.g. unprocessed agricultural products, healthcare, education).
     * No output VAT, no input VAT credit.
     */
    NON_TAXABLE,

    /**
     * Out of scope / not required to declare and pay VAT
     * (e.g. damages compensation, project transfers, gift vouchers/card issuance).
     */
    OUT_OF_SCOPE,

    STANDARD
}
