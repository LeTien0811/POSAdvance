package com.posadvance.platform.accounting.api.tax;

/**
 * Method of VAT calculation registered by the taxpayer with the tax authority.
 */
public enum TaxCalculationMethod {
    /**
     * Credit method (Phương pháp khấu trừ thuế):
     * VAT = Output VAT - Deductible Input VAT.
     * Line VAT for inclusive price: Amount - round(Amount / (1 + r)).
     */
    CREDIT_METHOD,

    /**
     * Direct method / percentage on revenue (Phương pháp tính trực tiếp trên GTGT / doanh thu):
     * VAT = Revenue * Direct Tax Rate % (Article 12 Law 48/2024/QH15).
     */
    DIRECT_METHOD
}

