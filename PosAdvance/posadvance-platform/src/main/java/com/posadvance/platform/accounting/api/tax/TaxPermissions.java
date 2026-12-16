package com.posadvance.platform.accounting.api.tax;

public final class TaxPermissions {
    /** Legacy raw code: compatibility only; unresolved runtime uses are PERMISSION_CONTRACT_GAP. */
    @Deprecated
    public static final String TAX_READ = "TAX_READ";
    /** Legacy raw code: compatibility only; unresolved runtime uses are PERMISSION_CONTRACT_GAP. */
    @Deprecated
    public static final String TAX_CREATE = "TAX_CREATE";
    /** Legacy raw code: compatibility only; unresolved runtime uses are PERMISSION_CONTRACT_GAP. */
    @Deprecated
    public static final String TAX_UPDATE = "TAX_UPDATE";
    public static final String TAX_REPORT = "TAX_REPORT";
    /** Legacy raw code: compatibility only; unresolved runtime uses are PERMISSION_CONTRACT_GAP. */
    @Deprecated
    public static final String TAX_APPROVE = "TAX_APPROVE";
    /** Legacy raw code: compatibility only; unresolved runtime uses are PERMISSION_CONTRACT_GAP. */
    @Deprecated
    public static final String TAX_REVOKE = "TAX_REVOKE";
    private TaxPermissions() { }

    // Permission Catalog V2. Membership/resource guards remain mandatory.
    public static final String ACCOUNTING_LEDGER_MANAGEMENT = "ACCOUNTING_LEDGER_MANAGEMENT";
    public static final String ACCOUNTING_RECONCILIATION = "ACCOUNTING_RECONCILIATION";
    public static final String ACCOUNTING_REPORT = "ACCOUNTING_REPORT";
    // DEC-AUTH-11: quyền mutation thử lại ghi sổ, tách khỏi ACCOUNTING_REPORT.
    public static final String ACCOUNTING_POSTING_RETRY = "ACCOUNTING_POSTING_RETRY";
    public static final String INVOICE_DIRECTORY = "INVOICE_DIRECTORY";
    public static final String INVOICE_MANAGEMENT = "INVOICE_MANAGEMENT";
    public static final String TAX_CLASSIFICATION_MANAGEMENT = "TAX_CLASSIFICATION_MANAGEMENT";
    public static final String TAX_EVIDENCE_VIEW = "TAX_EVIDENCE_VIEW";
    public static final String TAX_PROFILE_APPROVAL = "TAX_PROFILE_APPROVAL";
    public static final String TAX_PROFILE_CHANGE_REQUEST = "TAX_PROFILE_CHANGE_REQUEST";
    public static final String TAX_PROFILE_MANAGEMENT = "TAX_PROFILE_MANAGEMENT";
    public static final String TAX_PROFILE_VIEW = "TAX_PROFILE_VIEW";
    public static final String TAX_RULE_MANAGEMENT = "TAX_RULE_MANAGEMENT";
}
