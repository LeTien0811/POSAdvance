package com.posadvance.platform.finance.api;

/**
 * Standard Permission constants for Finance, Settlement, and Bank Account Management.
 * Follows principle of least privilege and strict multi-tenant authorization.
 */
public final class FinancePermissions {

    private FinancePermissions() {
    }

    /**
     * Legacy permission: View high-level business/financial reports.
     */
    /** Legacy raw code: compatibility only; unresolved runtime uses are PERMISSION_CONTRACT_GAP. */
    @Deprecated
    public static final String BUSINESS_REPORT_READ = "BUSINESS_REPORT_READ";

    /**
     * Permission to view merchant-wide finance overview and payment transactions.
     */
    /** Legacy raw code: compatibility only; unresolved runtime uses are PERMISSION_CONTRACT_GAP. */
    @Deprecated
    public static final String FINANCE_VIEW = "FINANCE_VIEW";

    /**
     * Permission to view store-scoped financial data and payment transactions.
     */
    /** Legacy raw code: compatibility only; unresolved runtime uses are PERMISSION_CONTRACT_GAP. */
    @Deprecated
    public static final String FINANCE_STORE_VIEW = "FINANCE_STORE_VIEW";

    /**
     * Permission to view bank account configurations with masked account numbers.
     */
    /** Legacy raw code: compatibility only; unresolved runtime uses are PERMISSION_CONTRACT_GAP. */
    @Deprecated
    public static final String FINANCE_BANK_VIEW = "FINANCE_BANK_VIEW";

    /**
     * Permission to view unmasked full bank account details.
     */
    /** Legacy raw code: compatibility only; unresolved runtime uses are PERMISSION_CONTRACT_GAP. */
    @Deprecated
    public static final String FINANCE_BANK_VIEW_FULL = "FINANCE_BANK_VIEW_FULL";

    /**
     * Permission to link or configure bank accounts and PayOS credentials.
     */
    /** Legacy raw code: compatibility only; unresolved runtime uses are PERMISSION_CONTRACT_GAP. */
    @Deprecated
    public static final String FINANCE_BANK_MANAGE = "FINANCE_BANK_MANAGE";

    /**
     * Permission to view Order-Payment reconciliation audit records.
     */
    /** Legacy raw code: compatibility only; unresolved runtime uses are PERMISSION_CONTRACT_GAP. */
    @Deprecated
    public static final String FINANCE_RECONCILE = "FINANCE_RECONCILE";

    /**
     * Permission to export financial and transaction logs.
     */
    /** Legacy raw code: compatibility only; unresolved runtime uses are PERMISSION_CONTRACT_GAP. */
    @Deprecated
    public static final String FINANCE_EXPORT = "FINANCE_EXPORT";

    // Permission Catalog V2. Membership/resource guards remain mandatory.
    public static final String CASH_FLOW_REPORT = "CASH_FLOW_REPORT";
    public static final String CASH_SHIFT_APPROVAL = "CASH_SHIFT_APPROVAL";
    public static final String CASH_SHIFT_MANAGEMENT = "CASH_SHIFT_MANAGEMENT";
    public static final String CASH_SHIFT_OPERATION = "CASH_SHIFT_OPERATION";
    public static final String CASH_SHIFT_RECONCILIATION = "CASH_SHIFT_RECONCILIATION";
    public static final String FINANCE_EXCEL_RECONCILIATION = "FINANCE_EXCEL_RECONCILIATION";
    public static final String FINANCIAL_REPORT = "FINANCIAL_REPORT";
    public static final String PAYMENT_CONFIGURATION = "PAYMENT_CONFIGURATION";
    public static final String PAYMENT_DIRECTORY = "PAYMENT_DIRECTORY";
    public static final String PAYMENT_EXCEPTION_MANAGEMENT = "PAYMENT_EXCEPTION_MANAGEMENT";
    public static final String PAYMENT_OPERATION = "PAYMENT_OPERATION";
    public static final String PAYMENT_PROVIDER_VERIFICATION = "PAYMENT_PROVIDER_VERIFICATION";
    public static final String PAYMENT_RECONCILIATION = "PAYMENT_RECONCILIATION";
    public static final String REFUND_APPROVAL = "REFUND_APPROVAL";
    public static final String REFUND_DISBURSEMENT = "REFUND_DISBURSEMENT";
    public static final String REFUND_HISTORY = "REFUND_HISTORY";
    public static final String REFUND_REQUEST = "REFUND_REQUEST";
}

