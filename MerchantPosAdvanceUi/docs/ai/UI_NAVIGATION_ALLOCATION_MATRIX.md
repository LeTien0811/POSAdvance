# 🧭 FINPOS DASHBOARD : UI NAVIGATION & FEATURE ALLOCATION MATRIX

> **Tài liệu tham chiếu:** UI Blueprint V2, Sổ tay Module Backend, Policy Manager Blueprint.  
> **Nguyên tắc phân định 3 cấp Workspace:**  
> - **BUSINESS:** Không gian điều phối tổng thể đa Merchant.  
> - **MERCHANT:** Không gian quản trị toàn diện một doanh nghiệp và các chi nhánh trực thuộc.  
> - **STORE:** Không gian vận hành tại điểm bán, quầy POS và kho của một cửa hàng cụ thể.  
> - **Xử lý nội bộ:** Các Use Case xử lý ngầm (cache, engine, fail-safe) được đánh dấu `INTERNAL`, không tính là thiếu giao diện.

---

## 1. Ma trận phân bổ 34 nhóm chức năng (Business: 10, Merchant: 13, Store: 11)

| Context | Menu group | Feature | Backend UC | Existing page | Route | Permission | Action | Readiness |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Business** | 1. Tổng quan | Danh bạ doanh nghiệp & KPI điều phối | CTX-01, BUS-01 | `BusinessPage` | `/dashboard/business` | Authenticated | `EXTEND` | `UI_CODED` |
| **Business** | 2. Quản lý doanh nghiệp | Tra cứu & Đăng ký doanh nghiệp | CTX-02, STORE-01 | `BusinessPage` | `/dashboard/business` | Authenticated | `EXTEND` | `UI_CODED` |
| **Business** | 3. Quản lý cửa hàng | Mạng lưới chi nhánh toàn hệ thống | STORE-01 | `StoreListPage` | `/dashboard/stores/list` | Authenticated | `REUSE` | `UI_CODED` |
| **Business** | 4. Hoạt động kinh doanh | Báo cáo kinh doanh đa Merchant | BUS-02 | `BusinessPage` | `/dashboard/business` | Authenticated | `EXTEND` | `BACKEND_API_GAP` |
| **Business** | 5. Kho hàng tổng hợp | Tra cứu tồn kho đa Merchant | INV-01 | `BusinessPage` | `/dashboard/business` | Authenticated | `EXTEND` | `BACKEND_API_GAP` |
| **Business** | 6. Tài chính và đối soát | Dòng tiền & Đối soát tập đoàn | FIN-01 | `BusinessPage` | `/dashboard/business` | Authenticated | `EXTEND` | `BACKEND_API_GAP` |
| **Business** | 7. Kế toán và thuế | Mẫu biểu & Chuẩn hóa kế toán | SETT-03 | `ExcelTemplatesPage` | `/dashboard/excel-templates` | Authenticated | `REUSE` | `UI_CODED` |
| **Business** | 8. Nhân sự và phân quyền | Quản trị thành viên toàn hệ thống | STAFF-01 | `StaffDirectoryPage` | `/dashboard/staff/directory` | Authenticated | `REUSE` | `UI_CODED` |
| **Business** | 9. Chính sách vận hành | Giám sát ma trận chính sách | PM-01 | `PolicyListPage` | `/dashboard/policies` | Authenticated | `REUSE` | `UI_CODED` |
| **Business** | 10. Chỉ tiêu và cảnh báo | Mục tiêu & Cảnh báo tập đoàn | BUS-03 | `TargetsPage` | `/dashboard/targets` | Authenticated | `CREATE` | `UI_CODED` |
| **Merchant** | 1. Tổng quan doanh nghiệp | Bảng điều khiển tài chính & dòng tiền | FIN-01 | `OverView` | `/dashboard/overview` | `FINANCE_REPORT` | `KEEP` | `UI_CODED` |
| **Merchant** | 2. Bán hàng và đơn hàng | Danh sách đơn hàng toàn Merchant | ORD-02 | `OrdersListPage` | `/dashboard/orders/list` | `ORDER_READ` | `KEEP` | `UI_CODED` |
| **Merchant** | 2. Bán hàng và đơn hàng | Chi tiết đơn hàng | ORD-03 | `OrderDetailPage` | `/dashboard/orders/detail/:id` | `ORDER_READ` | `KEEP` | `UI_CODED` |
| **Merchant** | 2. Bán hàng và đơn hàng | Hủy đơn hàng | ORD-04 | `OrderCancelPage` | `/dashboard/orders/cancel` | `ORDER_CANCEL` | `KEEP` | `UI_CODED` |
| **Merchant** | 2. Bán hàng và đơn hàng | Quản lý đổi trả & hoàn tiền | RET-01 | `SalesReturnManagementPage` | `/dashboard/orders/returns` | `ORDER_RETURN_READ` | `KEEP` | `UI_CODED` |
| **Merchant** | 2. Bán hàng và đơn hàng | Lịch sử giao dịch POS | ORD-05 | `Transactions` | `/dashboard/transactions` | `ORDER_READ` | `KEEP` | `UI_CODED` |
| **Merchant** | 3. Danh mục và sản phẩm | Quản trị cây danh mục sản phẩm | CAT-01 | `CategoryListPage` | `/dashboard/products/categories` | `CATEGORY_READ` | `KEEP` | `UI_CODED` |
| **Merchant** | 3. Danh mục và sản phẩm | Danh sách sản phẩm & mẫu template | PROD-01, PROD-02 | `ProductListPage` | `/dashboard/products/list` | `PRODUCT_READ` | `KEEP` | `UI_CODED` |
| **Merchant** | 4. Giá bán và khuyến mãi | Bảng giá cơ sở & chương trình KM | PRICE-01 | `PricingHubPage` | `/dashboard/products/pricing` | `PRICING_READ` | `KEEP` | `UI_CODED` |
| **Merchant** | 5. Kho hàng | Quản lý tồn kho & kiểm kê lô hàng | INV-01, INV-04 | `InventoryListPage` | `/dashboard/products/inventory` | `INVENTORY_READ` | `KEEP` | `UI_CODED` |
| **Merchant** | 5. Kho hàng | Lập phiếu nhập kho NCC | INV-02 | `StockReceiptPage` | `/dashboard/products/receipt` | `INVENTORY_RECEIVE` | `KEEP` | `UI_CODED` |
| **Merchant** | 5. Kho hàng | Xuất kho & điều chuyển Store | INV-03 | `StockTransferPage` | `/dashboard/products/transfer` | `INVENTORY_TRANSFER` | `KEEP` | `UI_CODED` |
| **Merchant** | 5. Kho hàng | Lịch sử & báo cáo nhập kho | INV-05 | `ImportReportsPage` | `/dashboard/products/import-reports` | `INVENTORY_READ` | `KEEP` | `UI_CODED` |
| **Merchant** | 6. Tài chính và thanh toán | Tổng quan dòng tiền & đối soát | FIN-01 | `MoneyOverviewPage` | `/dashboard/settlements/overview` | `FINANCE_VIEW` | `KEEP` | `UI_CODED` |
| **Merchant** | 6. Tài chính và thanh toán | Đối soát ngân hàng & PayOS | REC-01 | `ReconciliationPage` | `/dashboard/settlements/reconciliation` | `FINANCE_RECONCILE` | `KEEP` | `UI_CODED` |
| **Merchant** | 6. Tài chính và thanh toán | Tài khoản ngân hàng & thiết bị POS | SETT-02 | `BankPosPage` | `/dashboard/settlements/bank-pos` | `FINANCE_BANK_VIEW` | `KEEP` | `UI_CODED` |
| **Merchant** | 6. Tài chính và thanh toán | Cấu hình tích hợp PayOS Gateway | SETT-01 | `PayOsConfigPage` | `/dashboard/settlements/config` | `ownerOnly` | `KEEP` | `UI_CODED` |
| **Merchant** | 7. Kế toán và thuế | Sổ cái lịch sử giao dịch | FIN-02 | `TransactionHistoryPage` | `/dashboard/settlements/ledger/history` | `FINANCE_VIEW` | `KEEP` | `UI_CODED` |
| **Merchant** | 7. Kế toán và thuế | Dữ liệu thuế nháp theo TT 99 | TAX-01 | `DraftTaxDataPage` | `/dashboard/settlements/draft-tax-data` | `ROLE_MERCHANT_OWNER` | `KEEP` | `UI_CODED` |
| **Merchant** | 7. Kế toán và thuế | Hồ sơ thuế Merchant & Store | TAX-03 | `TaxProfilesPage` | `/dashboard/tax-profiles` | `TAX_READ` | `KEEP` | `UI_CODED` |
| **Merchant** | 7. Kế toán và thuế | Quản trị mẫu Excel xuất nhập | SETT-03 | `ExcelTemplatesPage` | `/dashboard/excel-templates` | `ownerOnly` | `KEEP` | `UI_CODED` |
| **Merchant** | 8. Chính sách vận hành | Tra cứu, tạo & phê duyệt Policy | PM-01 đến PM-15 | `PolicyListPage`, `PolicyDetailPage` | `/dashboard/policies` | `POLICY_MANAGE` | `EXTEND` | `UI_CODED` |
| **Merchant** | 9. Quản lý cửa hàng | Danh sách chi nhánh & cấu hình | STORE-01, STORE-02 | `StoreListPage` | `/dashboard/stores/list` | `STORE_READ` | `KEEP` | `UI_CODED` |
| **Merchant** | 10. Nhân sự và phân quyền | Danh bạ nhân sự Merchant | STAFF-01 | `StaffDirectoryPage` | `/dashboard/staff/directory` | `STAFF_READ` | `KEEP` | `UI_CODED` |
| **Merchant** | 10. Nhân sự và phân quyền | Lời mời thành viên qua email | STAFF-02 | `StaffInvitationsPage` | `/dashboard/staff/invitations` | `STAFF_MANAGE` | `KEEP` | `UI_CODED` |
| **Merchant** | 10. Nhân sự và phân quyền | Ma trận vai trò & quyền hạn | ROLE-01 | `RoleManagementPage` | `/dashboard/staff/roles` | `ROLE_READ` | `KEEP` | `UI_CODED` |
| **Merchant** | 11. Việc cần xử lý | Hàng đợi công việc phê duyệt | WQ-01 | `WorkQueuePage` | `/dashboard/work-queue` | `ORDER_READ` | `CREATE` | `UI_CODED` |
| **Merchant** | 12. Thiết lập doanh nghiệp | Hồ sơ pháp lý Merchant & KYC | SETT-05 | `MerchantSettingsPage` | `/dashboard/merchant_settings` | `ownerOnly` | `KEEP` | `UI_CODED` |
| **Merchant** | 13. Quản lý chỉ tiêu | Giao chỉ tiêu doanh số & kho | TGT-01 | `TargetsPage` | `/dashboard/targets` | `FINANCE_VIEW` | `CREATE` | `UI_CODED` |
| **Store** | 1. Tổng quan cửa hàng | Bảng điều khiển hoạt động điểm bán | FIN-01 | `OverView` | `/dashboard/overview` | `FINANCE_STORE_VIEW` | `REUSE` | `UI_CODED` |
| **Store** | 2. POS - Bán hàng | Màn hình bán hàng quầy thu ngân | ORD-01 | `OrderCreatePage` | `/dashboard/orders/create` | `ORDER_CREATE` | `KEEP` | `UI_CODED` |
| **Store** | 3. Đơn hàng và đổi trả | Danh sách đơn hàng tại quầy | ORD-02 | `OrdersListPage` | `/dashboard/orders/list` | `ORDER_READ` | `REUSE` | `UI_CODED` |
| **Store** | 3. Đơn hàng và đổi trả | Tiếp nhận yêu cầu đổi trả | RET-01 | `SalesReturnManagementPage` | `/dashboard/orders/returns` | `ORDER_RETURN_READ` | `REUSE` | `UI_CODED` |
| **Store** | 3. Đơn hàng và đổi trả | Hủy đơn thanh toán lỗi | ORD-04 | `OrderCancelPage` | `/dashboard/orders/cancel` | `ORDER_CANCEL` | `REUSE` | `UI_CODED` |
| **Store** | 4. Danh mục và sản phẩm | Sản phẩm khả dụng & nhận bán | PROD-03 | `ProductListPage` | `/dashboard/products/list` | `PRODUCT_READ` | `REUSE` | `UI_CODED` |
| **Store** | 4. Danh mục và sản phẩm | Tra cứu danh mục tại quầy | CAT-01 | `CategoryListPage` | `/dashboard/products/categories` | `CATEGORY_READ` | `REUSE` | `UI_CODED` |
| **Store** | 5. Giá bán và khuyến mãi | Xem giá & ghi đè giá cửa hàng | PRICE-01 | `PricingHubPage` | `/dashboard/products/pricing` | `PRICING_READ` | `REUSE` | `UI_CODED` |
| **Store** | 6. Kho hàng | Tồn kho thực tế tại quầy/kho | INV-01 | `InventoryListPage` | `/dashboard/products/inventory` | `INVENTORY_READ` | `REUSE` | `UI_CODED` |
| **Store** | 6. Kho hàng | Nhận hàng nhập kho | INV-02 | `StockReceiptPage` | `/dashboard/products/receipt` | `INVENTORY_RECEIVE` | `REUSE` | `UI_CODED` |
| **Store** | 6. Kho hàng | Điều chuyển & nhận hàng chuyển | INV-03 | `StockTransferPage` | `/dashboard/products/transfer` | `INVENTORY_TRANSFER` | `REUSE` | `UI_CODED` |
| **Store** | 7. Ca làm việc và thanh toán | Ca thu ngân, kiểm tiền & chốt ca | SHIFT-01 | `CashShiftsPage` | `/dashboard/settlements/cash-shifts` | `CASH_SHIFT_FUND` | `KEEP` | `UI_CODED` |
| **Store** | 7. Ca làm việc và thanh toán | Lịch sử giao dịch POS tại quầy | ORD-05 | `Transactions` | `/dashboard/transactions` | `FINANCE_STORE_VIEW` | `REUSE` | `UI_CODED` |
| **Store** | 8. Chính sách đang áp dụng | Tra cứu quy tắc hiệu lực (PM-09) | PM-09 | `PolicyListPage` | `/dashboard/policies` | Store Assigned | `REUSE` | `UI_CODED` |
| **Store** | 9. Nhân sự cửa hàng | Danh sách nhân sự tại điểm bán | STAFF-01 | `StaffDirectoryPage` | `/dashboard/staff/directory` | `STAFF_READ` | `REUSE` | `UI_CODED` |
| **Store** | 10. Thiết lập cửa hàng | Biểu mẫu in ấn & chứng từ quầy | SETT-04 | `ExcelTemplatesPage` | `/dashboard/store-forms` | Store Assigned | `REUSE` | `UI_CODED` |
| **Store** | 11. Chỉ tiêu | Theo dõi chỉ tiêu ca & ngày | TGT-01 | `TargetsPage` | `/dashboard/targets` | Store Assigned | `REUSE` | `UI_CODED` |

---

## 2. Đối chiếu chi tiết 15 Use Cases Policy Manager (PM-01 đến PM-15)

| Use Case | Tên quy trình | UI Implementation | Route | Phân loại | Mức độ sẵn sàng |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **PM-01** | Policy Catalog Search & Definition | `PolicyListPage`, `PolicyDetailPage` | `/dashboard/policies` | `CREATE` | `UI_CODED` |
| **PM-02** | Draft Version Management & Edit | `PolicyDetailPage`, `PolicyCreateModal` | `/dashboard/policies/:id` | `CREATE` | `UI_CODED` |
| **PM-03** | Approval Workflow (Submit, Approve, Reject) | `PolicyDetailPage` (Action Dialogs) | `/dashboard/policies/:id` | `CREATE` | `UI_CODED` |
| **PM-04** | Version Activation & Revisioning | `PolicyDetailPage` (Tab Versions) | `/dashboard/policies/:id` | `CREATE` | `UI_CODED` |
| **PM-05** | Policy Audit Trail & History Tra cứu | `PolicyDetailPage` (Tab Audit) | `/dashboard/policies/:id` | `CREATE` | `UI_CODED` |
| **PM-06** | Assignment & Store Distribution | `PolicyDetailPage` (Tab Phân phối) | `/dashboard/policies/:id` | `CREATE` | `UI_CODED` |
| **PM-07** | Version History Comparison | `PolicyDetailPage` (Tab Phiên bản) | `/dashboard/policies/:id` | `CREATE` | `UI_CODED` |
| **PM-08** | Parameter Schema & Typed Values | `PolicyCreateModalComponent` | Modal | `CREATE` | `UI_CODED` |
| **PM-09** | Effective Policy Resolution Context | `PolicyDetailPage` (Tab Tham số) | `/dashboard/policies/:id` | `CREATE` | `UI_CODED` |
| **PM-10** | Dry-run Rule Simulation | `PolicyDetailPage` (Tab Mô phỏng) | `/dashboard/policies/:id` | `CREATE` | `UI_CODED` |
| **PM-11** | Policy Conflict Detection | `PolicyDetailPage` (Alert Panel) | `/dashboard/policies/:id` | `EXTEND` | `UI_CODED` |
| **PM-12** | Governance Transition & Impact Preview | `PolicyDetailPage` (Preview Panel) | `/dashboard/policies/:id` | `CREATE` | `PARTIAL` (Backend lacks REST controller) |
| **PM-13** | RuleType Specifications | `PolicyCreateModalComponent` | Modal | `CREATE` | `UI_CODED` |
| **PM-14** | Runtime Integration, Cache & Fail-safe | Backend Policy Engine | N/A | `INTERNAL` | `INTERNAL` (Xử lý ngầm backend) |
| **PM-15** | Regulatory Provenance & Legal Verification | `PolicyDetailPage` (Provenance Card) | `/dashboard/policies/:id` | `CREATE` | `UI_CODED` |
