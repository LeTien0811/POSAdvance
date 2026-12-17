-- WP-06 / DEC-GRAD-01: ACCOUNTING là capability độc lập với FINANCE.
-- V5_74 dành riêng cho Business Activity của Owner, không dùng tại đây.
-- Chỉ seed definition; readiness thật do AccountingCapabilityOperations kiểm chứng
-- (hệ thống tài khoản + hồ sơ thuế đã phê duyệt), không bypass fail-closed.
INSERT INTO group_schema.capability_definition (code, name, description, status)
VALUES ('ACCOUNTING', 'Kế toán & Thuế',
        'Sổ kế toán, bút toán và tổng hợp dữ liệu phục vụ khai thuế.', 'ACTIVE')
ON CONFLICT (code) DO NOTHING;
