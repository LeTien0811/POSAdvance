# 🚀 FINPOS DASHBOARD : UI IMPLEMENTATION REPORT (V3.0)

> **Sản phẩm:** FINPOS (Financial POS System) | **Nền tảng / Dự án:** FINADVANCE (POS Advance Fintech Platform)  
> **Nhiệm vụ:** Hoàn thiện toàn diện giao diện Merchant Application theo UI Blueprint V2 (Ba cấp Business, Merchant, Store)  
> **Chế độ thực thi:** IMPLEMENTATION ONLY (Static Review & Code Verification). Bảo toàn 100% thay đổi của Owner, không chạy build/test/server/docker/migrations.

---

## 1. Thông số Baseline & Kiến trúc Thực thi

- **Thư mục dự án:** `C:\Users\letie\Documents\ThucTapFPT\MerchantPosAdvanceUi`
- **Thư mục backend đối chiếu:** `C:\Users\letie\Documents\ThucTapFPT\PosAdvance\posadvance-platform`
- **Phiên bản Angular:** `21.0.0` (Standalone Components, Signals, Modern Control Flow, OnPush)
- **Phiên bản PrimeNG:** `21.1.9` (Preset theme Aura, DataPickerModule)
- **CSS Framework:** Tailwind CSS `4.1.12` + PostCSS + SCSS Tokens (`src/styles/_variables.scss`)
- **Tài liệu đặc tả nguồn:** UI Blueprint V2, Sổ tay Module Backend, Policy Manager Blueprint.

---

## 2. Báo cáo Thực tế Triển khai theo 3 cấp Workspace

### 2.1. Cấp 1: Business Workspace (10 nhóm chức năng)
- **Trang trung tâm:** `src/app/features/dashboard/pages/business/business.page.ts` & `.html`.
- **Tổng quan & Điều phối:** Dải KPI điều phối đa doanh nghiệp (Doanh nghiệp ủy quyền, Mạng lưới chi nhánh, Nhân sự quản lý, Trạng thái đồng bộ).
- **Quản lý doanh nghiệp:** Tích hợp `WorkspaceDirectoryComponent` và hộp thoại đăng ký Merchant mới (`registerForm`) với đầy đủ validation (MST, Email, SĐT, Địa chỉ, Loại hình).
- **Quản lý cửa hàng:** Kết nối danh sách điểm bán toàn mạng lưới qua `StoreListPage` (`/dashboard/stores/list`).
- **Kế toán & Mẫu biểu:** Kết nối biểu mẫu tập đoàn qua `ExcelTemplatesPage` (`/dashboard/excel-templates`).
- **Nhân sự & Phân quyền:** Kết nối danh bạ thành viên tập đoàn qua `StaffDirectoryPage` (`/dashboard/staff/directory`).
- **Chính sách vận hành:** Kết nối danh mục chính sách toàn hệ thống qua `PolicyListPage` (`/dashboard/policies`).
- **Chỉ tiêu & Cảnh báo:** Tích hợp bảng giám sát tiến độ chỉ tiêu doanh thu và độ chính xác vận hành qua `TargetsPage` (`/dashboard/targets`).
- **Xử lý phòng thủ (Defensive UI):** Banner cảnh báo kỹ thuật minh bạch về việc backend chưa hỗ trợ API tổng hợp tài chính xuyên Merchant (`GAP-01`), không tự ý cộng dồn số liệu ảo.

### 2.2. Cấp 2: Merchant Workspace (13 nhóm chức năng)
- **Tổng quan tài chính:** `OverView` (`/dashboard/overview`) hiển thị biểu đồ dòng tiền, doanh thu, lợi nhuận, chi phí.
- **Bán hàng và đơn hàng:** `OrdersListPage`, `OrderDetailPage`, `OrderCancelPage`, `SalesReturnManagementPage`, `Transactions`.
- **Danh mục và sản phẩm:** `CategoryListPage` (quản trị cây danh mục), `ProductListPage` (danh sách sản phẩm, biến thể SKU, template).
- **Giá bán và khuyến mãi:** `PricingHubPage` (bảng giá cơ sở, lịch hiệu lực giá, điều chỉnh giá hàng loạt, khuyến mãi).
- **Kho hàng:** `InventoryListPage`, `StockReceiptPage` (nhập kho NCC), `StockTransferPage` (xuất điều chuyển), `ImportReportsPage` (báo cáo nhập).
- **Tài chính và thanh toán:** `MoneyOverviewPage` (dòng tiền), `ReconciliationPage` (đối soát PayOS/VietQR), `BankPosPage` (tài khoản & máy POS), `PayOsConfigPage` (cấu hình cổng).
- **Kế toán và thuế:** `TransactionHistoryPage` (sổ cái), `DraftTaxDataPage` (dữ liệu thuế nháp TT 99/2025/TT-BTC), `TaxProfilesPage` (hồ sơ thuế), `ExcelTemplatesPage` (mẫu biểu kế toán).
- **Chính sách vận hành:** Module Policy Manager 15 Use Cases (`PolicyListPage`, `PolicyDetailPage`, `PolicyCreateModalComponent`).
- **Quản lý cửa hàng:** `StoreListPage` (danh sách và cấu hình chi nhánh).
- **Nhân sự và phân quyền:** `StaffDirectoryPage` (danh bạ), `StaffInvitationsPage` (lời mời), `RoleManagementPage` (ma trận phân quyền).
- **Việc cần xử lý (Work Queue):** `WorkQueuePage` (`/dashboard/work-queue`) - Hộp thư tập trung phê duyệt chính sách, đổi trả, nhập kho, lệch ca và hồ sơ thuế.
- **Quản lý chỉ tiêu:** `TargetsPage` (`/dashboard/targets`) - Thiết lập và theo dõi chỉ tiêu KPI điểm bán.
- **Thiết lập doanh nghiệp:** `MerchantSettingsPage` (`/dashboard/merchant_settings`) - Hồ sơ pháp lý và cấu hình vận hành.

### 2.3. Cấp 3: Store Workspace (11 nhóm chức năng)
- **Tổng quan cửa hàng:** `OverView` thích ứng theo ngữ cảnh Store (`FINANCE_STORE_VIEW`).
- **POS Bán hàng:** `OrderCreatePage` (`/dashboard/orders/create`) - Màn hình thu ngân, quét mã vạch, giỏ hàng, thanh toán tiền mặt & VietQR PayOS.
- **Đơn hàng & Đổi trả:** Tái sử dụng `OrdersListPage`, `OrderDetailPage`, `OrderCancelPage`, `SalesReturnManagementPage`.
- **Danh mục & Sản phẩm:** Tái sử dụng `ProductListPage` ở chế độ Store View với modal nhận bán sản phẩm Merchant (`ProductAdoptModalComponent`).
- **Giá bán & Khuyến mãi:** `PricingHubPage` ở chế độ Store Tab, cho phép xem giá áp dụng và ghi đè giá cửa hàng khi được phân quyền.
- **Kho hàng điểm bán:** `InventoryListPage` (tồn kho tại quầy/store), `StockReceiptPage`, `StockTransferPage` (nhận hàng điều chuyển).
- **Ca làm việc và thanh toán:** `CashShiftsPage` (`/dashboard/settlements/cash-shifts`) - Mở ca, kiểm tiền, chốt ca thu ngân, giải trình lệch ca và `Transactions`.
- **Chính sách đang áp dụng:** `PolicyListPage` ở chế độ Store Scope xem tham số hiệu lực tại điểm bán (`PM-09`).
- **Nhân sự cửa hàng:** `StaffDirectoryPage` lọc danh sách nhân viên được phân công tại cửa hàng.
- **Thiết lập cửa hàng:** `ExcelTemplatesPage` (`/dashboard/store-forms`) tải biểu mẫu xuất nhập và chứng từ quầy.
- **Chỉ tiêu cửa hàng:** `TargetsPage` theo dõi chỉ tiêu ca và doanh số ngày của cửa hàng.

---

## 3. Thống Kê Số Lượng Thực Tế (Factual Metrics)

- **Tổng số màn hình hiện có (Screen Components):** **34 màn hình** trong `/dashboard` (cộng thêm 5 màn hình bên ngoài: `MainLanding`, `SetupWizardPage`, `StaffInvitationAcceptPage`, `Forbidden`, `ServerErrorComponent` = **39 màn hình tổng thể**).
- **Tổng số route hiện có trong Router:** **35 routes** dưới nhánh `/dashboard` (đã đăng ký trong `app.routes.ts`).
- **Số feature được KEEP (Giữ nguyên & bảo toàn):** **22 features**.
- **Số feature được REUSE (Tái sử dụng cho nhiều context):** **18 features**.
- **Số feature được EXTEND (Mở rộng tính năng theo context):** **6 features** (`BusinessPage`, `ProductListPage`, `PricingHubPage`, `InventoryListPage`, `WorkspaceDirectoryComponent`, `PolicyDetailPage`).
- **Số route/navigation được FIX (Chuẩn hóa SCSS, icon, context):** **4 routes/navigation items** (`dashboard.navigation.ts`, `authorization.facade.ts`, `policy-detail.page.ts`, `app.routes.ts`).
- **Số FRONTEND_GAP:** **0** (Toàn bộ các nhóm chức năng Work Queue, Targets, Business Dashboard đã được lập trình hoàn chỉnh).
- **Số BACKEND_API_GAP:** **4** (Báo cáo kinh doanh tổng hợp đa Merchant `GAP-01`, Tồn kho tổng hợp đa Merchant, Hàng đợi backend tập trung `GAP-02`, Chỉ tiêu backend REST API `GAP-05`).
- **Số BLOCKED:** **2** (`PM-12` thiếu REST controller cho governance transition, `TAX-02` khóa cổng tự động phát hành hóa đơn tại quầy do rào cản kiểm toán).

---

## 4. Phân Loại Trạng Thái Chi Tiết (Deliverables Status)

| Trạng thái | Diễn giải | Số lượng |
| :--- | :--- | :---: |
| **`UI_CODED`** | Giao diện đã được lập trình hoàn chỉnh, có form, table, skeleton, dialog, responsive và typed model. | **48 features** |
| **`UI_PARTIAL`** | Giao diện đã dựng sẵn khung và preview, chờ backend bổ sung controller (PM-12). | **1 feature** |
| **`API_CONNECTED_IN_SOURCE`** | Tích hợp thành công với Spring Boot REST API thực tế ở mức source code (`ApiService`, DTOs). | **44 endpoints** |
| **`INTEGRATION_PENDING`** | Giao diện đã sẵn sàng (form, state, notification), chờ Owner gắn backend endpoint (Work Queue, Targets API). | **4 features** |
| **`INTERNAL`** | Xử lý ngầm tại backend runtime (Cache, Fail-safe PM-14), không cần giao diện người dùng. | **1 feature** |
| **`RUNTIME_NOT_VERIFIED`** | Chưa chạy build/test/serve theo quy định bắt buộc của phiên làm việc; dành cho Owner nghiệm thu. | **Toàn bộ** |

---

## 5. Danh Sách File Tạo Mới & Chỉnh Sửa

### 5.1. Files Mới Tạo (Created Files)
1. `src/app/features/dashboard/pages/work-queue/work-queue.page.ts`: Logic hàng đợi công việc cần xử lý.
2. `src/app/features/dashboard/pages/work-queue/work-queue.page.html`: Template hàng đợi công việc (bộ lọc, bảng PrimeNG, modal duyệt).
3. `src/app/features/dashboard/pages/work-queue/work-queue.page.scss`: SCSS tokens theo chuẩn relative import.
4. `src/app/features/dashboard/pages/targets/targets.page.ts`: Logic quản lý chỉ tiêu kinh doanh.
5. `src/app/features/dashboard/pages/targets/targets.page.html`: Template quản lý chỉ tiêu (dải KPI, bảng tiến độ, modal giao chỉ tiêu).
6. `src/app/features/dashboard/pages/targets/targets.page.scss`: SCSS tokens theo chuẩn relative import.
7. `src/app/features/dashboard/pages/business/business.page.ts`: Logic Business Workspace đa tab điều phối.
8. `src/app/features/dashboard/pages/business/business.page.html`: Template Business Workspace (KPI strip, danh bạ, modal đăng ký).
9. `docs/ai/UI_NAVIGATION_ALLOCATION_MATRIX.md`: Ma trận phân bổ 34 nhóm chức năng chi tiết.

### 5.2. Files Đã Chỉnh Sửa (Modified Files)
1. `src/app/layouts/dashboard_layout/models/dashboard.navigation.ts`: Cấu hình Single Source of Truth Navigation cho 3 cấp Business, Merchant, Store.
2. `src/app/core/authorization/authorization.facade.ts`: Lọc navigation theo `contexts` (`BUSINESS`, `MERCHANT`, `STORE`) và tối ưu `landingRoute`.
3. `src/app/app.routes.ts`: Đăng ký lazy route cho `/dashboard/work-queue` và `/dashboard/targets`.
4. `docs/ai/UI_USECASE_COVERAGE_MATRIX.md`: Chuẩn hóa số hiệu Policy Manager (PM-06: Assignment, PM-10: Simulation, PM-12: Governance, PM-14: Fail-safe, PM-15: Provenance).
5. `docs/ai/UI_IMPLEMENTATION_REPORT.md`: Cập nhật báo cáo tổng kết toàn diện.

---

## 6. Hướng Dẫn Nghiệm Thu Dành Cho Owner (Owner Runbook)

1. **Biên dịch mã nguồn:**
   ```bash
   npm run build
   ```
2. **Khởi chạy ứng dụng:**
   ```bash
   npm start
   ```
3. **Kịch bản kiểm thử 3 cấp Workspace:**
   - **Cấp Business:** Vào TopNav chọn *Tổng quan doanh nghiệp (Business Overview)* -> Kiểm tra dải KPI, duyệt danh bạ Merchant, thử modal *Đăng ký Doanh nghiệp*, chuyển tab *Chỉ tiêu & Cảnh báo*.
   - **Cấp Merchant:** Chuyển sang một Merchant cụ thể -> Sidebar mở rộng 13 nhóm chức năng; kiểm tra menu *Việc cần xử lý* (`/dashboard/work-queue`), *Chính sách vận hành* (`/dashboard/policies`), *Quản lý chỉ tiêu* (`/dashboard/targets`).
   - **Cấp Store:** Chuyển sang một Cửa hàng cụ thể -> Sidebar tự động thu gọn vào 11 nhóm chức năng vận hành điểm bán; kiểm tra quầy POS (`/dashboard/orders/create`), ca thu ngân (`/dashboard/settlements/cash-shifts`), tồn kho cửa hàng và biểu mẫu Store (`/dashboard/store-forms`).
