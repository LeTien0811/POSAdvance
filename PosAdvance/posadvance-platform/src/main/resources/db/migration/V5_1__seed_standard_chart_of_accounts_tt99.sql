-- ==============================================================================
-- FINPOS ACCOUNTING FOUNDATION — V5.1 SEED STANDARD CHART OF ACCOUNTS (TT99)
-- ==============================================================================
-- Baseline: Thông tư 99/2025/TT-BTC Phụ lục II (Chế độ Kế toán Doanh nghiệp)
-- Bãi bỏ Tài khoản 521 (Giảm trừ doanh thu ghi trực tiếp bên Nợ TK 511)
-- Hệ thống tài khoản mẫu chuẩn mực cấp quốc gia (is_system_standard = true)
-- ==============================================================================

DO $$
DECLARE
    v_coa_id UUID := '00000000-0000-0000-0000-000000000099';
BEGIN
    -- 1. Insert Chart of Accounts Template
    INSERT INTO accounting_schema.chart_of_accounts (
        id, merchant_id, code, name, regime, is_system_standard, is_active
    ) VALUES (
        v_coa_id, NULL, 'COA-TT99-STANDARD', 
        'Hệ thống Tài khoản Kế toán Doanh nghiệp Chuẩn Thông tư 99/2025/TT-BTC', 
        'CIRCULAR_99', true, true
    ) ON CONFLICT DO NOTHING;

    -- 2. Insert Standard Accounts
    -- LOẠI 1: TÀI SẢN NGẮN HẠN
    INSERT INTO accounting_schema.accounts (chart_of_accounts_id, merchant_id, code, name, category, nature, parent_code, account_level, is_postable) VALUES
    (v_coa_id, NULL, '111', 'Tiền mặt', 'ASSET', 'DEBIT', NULL, 1, false),
    (v_coa_id, NULL, '1111', 'Tiền Việt Nam', 'ASSET', 'DEBIT', '111', 2, true),
    (v_coa_id, NULL, '1112', 'Ngoại tệ', 'ASSET', 'DEBIT', '111', 2, true),
    (v_coa_id, NULL, '112', 'Tiền gửi ngân hàng', 'ASSET', 'DEBIT', NULL, 1, false),
    (v_coa_id, NULL, '1121', 'Tiền Việt Nam', 'ASSET', 'DEBIT', '112', 2, true),
    (v_coa_id, NULL, '1122', 'Ngoại tệ', 'ASSET', 'DEBIT', '112', 2, true),
    (v_coa_id, NULL, '113', 'Tiền đang chuyển', 'ASSET', 'DEBIT', NULL, 1, true),
    (v_coa_id, NULL, '131', 'Phải thu của khách hàng', 'ASSET', 'DUAL', NULL, 1, true),
    (v_coa_id, NULL, '133', 'Thuế GTGT được khấu trừ', 'ASSET', 'DEBIT', NULL, 1, false),
    (v_coa_id, NULL, '1331', 'Thuế GTGT được khấu trừ của hàng hóa, dịch vụ', 'ASSET', 'DEBIT', '133', 2, true),
    (v_coa_id, NULL, '1332', 'Thuế GTGT được khấu trừ của tài sản cố định', 'ASSET', 'DEBIT', '133', 2, true),
    (v_coa_id, NULL, '156', 'Hàng hóa', 'ASSET', 'DEBIT', NULL, 1, false),
    (v_coa_id, NULL, '1561', 'Giá mua hàng hóa', 'ASSET', 'DEBIT', '156', 2, true),
    (v_coa_id, NULL, '1562', 'Chi phí thu mua hàng hóa', 'ASSET', 'DEBIT', '156', 2, true),

    -- LOẠI 2: TÀI SẢN DÀI HẠN
    (v_coa_id, NULL, '211', 'Tài sản cố định hữu hình', 'ASSET', 'DEBIT', NULL, 1, true),
    (v_coa_id, NULL, '214', 'Hao mòn tài sản cố định', 'ASSET', 'CREDIT', NULL, 1, true),

    -- LOẠI 3: NỢ PHẢI TRẢ
    (v_coa_id, NULL, '331', 'Phải trả cho người bán', 'LIABILITY', 'DUAL', NULL, 1, true),
    (v_coa_id, NULL, '333', 'Thuế và các khoản phải nộp Nhà nước', 'LIABILITY', 'CREDIT', NULL, 1, false),
    (v_coa_id, NULL, '3331', 'Thuế giá trị gia tăng phải nộp', 'LIABILITY', 'CREDIT', '333', 2, false),
    (v_coa_id, NULL, '33311', 'Thuế GTGT đầu ra', 'LIABILITY', 'CREDIT', '3331', 3, true),
    (v_coa_id, NULL, '3332', 'Thuế tiêu thụ đặc biệt', 'LIABILITY', 'CREDIT', '333', 2, true),
    (v_coa_id, NULL, '3334', 'Thuế thu nhập doanh nghiệp', 'LIABILITY', 'CREDIT', '333', 2, true),
    (v_coa_id, NULL, '3338', 'Các loại thuế khác', 'LIABILITY', 'CREDIT', '333', 2, true),
    (v_coa_id, NULL, '334', 'Phải trả người lao động', 'LIABILITY', 'CREDIT', NULL, 1, true),
    (v_coa_id, NULL, '338', 'Phải trả, phải nộp khác', 'LIABILITY', 'CREDIT', NULL, 1, false),
    (v_coa_id, NULL, '3387', 'Doanh thu chưa thực hiện', 'LIABILITY', 'CREDIT', '338', 2, true),
    (v_coa_id, NULL, '3388', 'Phải trả khác', 'LIABILITY', 'CREDIT', '338', 2, true),

    -- LOẠI 4: VỐN CHỦ SỞ HỮU
    (v_coa_id, NULL, '411', 'Vốn đầu tư của chủ sở hữu', 'EQUITY', 'CREDIT', NULL, 1, true),
    (v_coa_id, NULL, '421', 'Lợi nhuận sau thuế chưa phân phối', 'EQUITY', 'DUAL', NULL, 1, false),
    (v_coa_id, NULL, '4211', 'Lợi nhuận chưa phân phối năm trước', 'EQUITY', 'DUAL', '421', 2, true),
    (v_coa_id, NULL, '4212', 'Lợi nhuận chưa phân phối năm nay', 'EQUITY', 'DUAL', '421', 2, true),

    -- LOẠI 5: DOANH THU (KHÔNG DÙNG TK 521 THEO TT99)
    (v_coa_id, NULL, '511', 'Doanh thu bán hàng và cung cấp dịch vụ', 'REVENUE', 'CREDIT', NULL, 1, false),
    (v_coa_id, NULL, '5111', 'Doanh thu bán lẻ hàng hóa', 'REVENUE', 'CREDIT', '511', 2, true),
    (v_coa_id, NULL, '5112', 'Doanh thu bán thành phẩm', 'REVENUE', 'CREDIT', '511', 2, true),
    (v_coa_id, NULL, '5113', 'Doanh thu cung cấp dịch vụ', 'REVENUE', 'CREDIT', '511', 2, true),
    (v_coa_id, NULL, '515', 'Doanh thu hoạt động tài chính', 'REVENUE', 'CREDIT', NULL, 1, true),

    -- LOẠI 6: CHI PHÍ SẢN XUẤT, KINH DOANH
    (v_coa_id, NULL, '632', 'Giá vốn hàng bán', 'EXPENSE', 'DEBIT', NULL, 1, true),
    (v_coa_id, NULL, '635', 'Chi phí tài chính', 'EXPENSE', 'DEBIT', NULL, 1, true),
    (v_coa_id, NULL, '642', 'Chi phí quản lý kinh doanh', 'EXPENSE', 'DEBIT', NULL, 1, false),
    (v_coa_id, NULL, '6421', 'Chi phí bán hàng', 'EXPENSE', 'DEBIT', '642', 2, true),
    (v_coa_id, NULL, '6422', 'Chi phí quản lý doanh nghiệp', 'EXPENSE', 'DEBIT', '642', 2, true),

    -- LOẠI 7 & 8: THU NHẬP & CHI PHÍ KHÁC
    (v_coa_id, NULL, '711', 'Thu nhập khác', 'REVENUE', 'CREDIT', NULL, 1, true),
    (v_coa_id, NULL, '811', 'Chi phí khác', 'EXPENSE', 'DEBIT', NULL, 1, true),

    -- LOẠI 9: XÁC ĐỊNH KẾT QUẢ KINH DOANH
    (v_coa_id, NULL, '911', 'Xác định kết quả kinh doanh', 'EXPENSE', 'DUAL', NULL, 1, true)
    ON CONFLICT DO NOTHING;

END $$;
