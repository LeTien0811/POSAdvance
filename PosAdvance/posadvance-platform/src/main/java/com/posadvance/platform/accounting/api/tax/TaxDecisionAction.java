package com.posadvance.platform.accounting.api.tax;

/** CONFIGURE (TAX-UNLOCK-1): sự kiện cấu hình trực tiếp, không phê duyệt; chỉ TaxConfigurationService tạo. */
public enum TaxDecisionAction { SUBMIT, APPROVE, REJECT, SUPERSEDE, REVOKE, CONFIGURE }
