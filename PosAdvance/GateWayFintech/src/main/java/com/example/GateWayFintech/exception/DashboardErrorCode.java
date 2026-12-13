package com.example.GateWayFintech.exception;

public enum DashboardErrorCode {
    BANK_HUB_TIMEOUT("ERR_DASH_001", "Hệ thống liên kết ngân hàng đang bận."),
    LEDGER_CALCULATION_FAIL("ERR_DASH_002", "Đang đồng bộ sổ cái, số liệu tạm thời gián đoạn."),
    BUDGET_PARSE_ERROR("ERR_DASH_003", "Chưa thể tổng hợp biểu đồ thu/chi ngay lúc này."),
    TRANSACTION_FETCH_FAIL("ERR_DASH_004", "Hệ thống truy xuất lịch sử giao dịch đang bận.");

    private final String code;
    private final String userMessage;

    DashboardErrorCode(String code, String userMessage) {
        this.code = code;
        this.userMessage = userMessage;
    }

    public String getCode() {
        return code;
    }

    public String getUserMessage() {
        return userMessage;
    }
}
