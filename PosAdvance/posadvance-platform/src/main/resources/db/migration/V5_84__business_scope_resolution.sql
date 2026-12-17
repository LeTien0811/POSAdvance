-- V5_84: Chốt permission_scope cho 29 mã BUSINESS còn NULL sau V5_83 (REVIEW-07, DEC-AUTH-10).
-- Evidence consumer (candidate branch, search 2026-12-16):
--  STORE-bound: orders.store_id + POS tại cửa hàng; inventory per-Store (StockManagementService);
--   CashShiftStore/CashFundingService theo ca cửa hàng; sales return gắn order/store; disposal từ tồn kho Store.
--  MERCHANT-level: CustomerController/SupplierController/LoyaltyService thuộc Merchant (khách/NCC/điểm dùng chung các Store);
--   Promotion scopes MERCHANT/STORE nhưng cấu hình khuyến mãi cấp Merchant (DEC pricing), store override riêng.
-- Chỉ UPDATE khi scope còn NULL, không ghi đè phân loại/scope đã duyệt. Không INSERT mã mới.
-- Role template mechanism: BusinessRoles.initialRole + BusinessRoleManagementService.copyRole (audit ROLE_TEMPLATE_COPIED)
--   là cơ chế template hiện hữu (role mẫu initial -> copy), không có bảng role_template riêng.
--   Preset đề xuất (seed initial roles sau khi classification backfill duyệt): Nhân viên bán hàng (STORE: ORDER_CREATE/READ/UPDATE,
--   ORDER_PAYMENT_CONFIRM), Thu ngân (STORE: ORDER_READ, CASH_SHIFT_FUND), Nhân viên kho (STORE: INVENTORY_READ/RECEIVE/TRANSFER),
--   Quản lý cửa hàng (STORE + ORDER_CANCEL, INVENTORY_ADJUST), Kế toán bán hàng (MERCHANT: FINANCE_VIEW, TAX_READ),
--   Kế toán thuế (MERCHANT: TAX_REPORT + ACCOUNTING_POSTING_RETRY protected, Owner grant).
--   Preset chỉ gồm REDELEGABLE; protected không tự cấp qua template thường (DEC-AUTH-03).

UPDATE authorization_schema.permissions
SET permission_scope = 'STORE'
WHERE permission_scope IS NULL
  AND code IN (
    'CASH_SHIFT_FLOAT_CONFIGURE','CASH_SHIFT_FUND',
    'INVENTORY_ADJUST','INVENTORY_COST_VIEW','INVENTORY_READ','INVENTORY_RECEIVE','INVENTORY_RECONCILE','INVENTORY_TRANSFER',
    'ORDER_CANCEL','ORDER_CREATE','ORDER_PAYMENT_CONFIRM','ORDER_READ','ORDER_REFUND','ORDER_UPDATE',
    'SALES_REFUND_EXECUTE','SALES_RETURN_INSPECT','SALES_RETURN_REFUND_APPROVE','SALES_RETURN_REQUEST_CREATE',
    'STOCK_DISPOSAL_APPROVE'
  );

UPDATE authorization_schema.permissions
SET permission_scope = 'MERCHANT'
WHERE permission_scope IS NULL
  AND code IN (
    'CUSTOMER_DIRECTORY','CUSTOMER_OPERATION',
    'LOYALTY_DIRECTORY','LOYALTY_OPERATION',
    'PROMOTION_CREATE','PROMOTION_DELETE','PROMOTION_READ','PROMOTION_UPDATE',
    'SUPPLIER_DIRECTORY','SUPPLIER_OPERATION'
  );
