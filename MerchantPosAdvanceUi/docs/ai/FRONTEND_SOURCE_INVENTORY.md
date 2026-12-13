# 📦 FINPOS DASHBOARD : FRONTEND SOURCE INVENTORY

> **Dự án:** POSADVANCE (FINPOS / FINADVANCE Dashboard)  
> **Ngăn xếp công nghệ:** Angular 21 Standalone + PrimeNG 21 (Aura Theme) + Tailwind CSS 4 + SCSS  
> **Phạm vi kiểm kê:** Toàn bộ cấu trúc source code hiện hữu, routing, layout, state, shared components và services.

---

## 1. Cấu trúc tổng quan & Entry Points

| Thành phần | Vị trí thực tế | Vai trò kiến trúc | Trạng thái |
|---|---|---|---|
| **Root Config** | `src/app/app.config.ts` | Khởi tạo App providers: Aura theme (`providePrimeNG`), Router, HttpClient, Keycloak session initialization. | `KEEP` |
| **Root Component** | `src/app/app.ts` | Router outlet chính + `<p-toast>`. | `KEEP` |
| **Icons SSOT** | `src/app/app.icons.ts` | Đăng ký tập trung tất cả Icon Heroicons & Material Icons. Đã đăng ký `matSecurityOutline`. | `KEEP` |
| **Main Routing** | `src/app/app.routes.ts` | Cấu hình định tuyến toàn ứng dụng, tích hợp Auth Guard, Permission Guard, bảo vệ scope theo Business/Merchant/Store. | `EXTEND` |
| **Global Styles** | `src/styles.css` / `src/styles/` | `@theme` Tailwind CSS v4, `_variables.scss`, `_mixins.scss`, `app.scss`. | `KEEP` |

---

## 2. Layouts & Navigation Infrastructure

| Thành phần | Vị trí thực tế | Ghi chú & Trách nhiệm | Trạng thái |
|---|---|---|---|
| **Dashboard Layout** | `src/app/layouts/dashboard_layout/pages/dashboard_layout.component.ts` | Khung Dashboard Shell: Sidebar thu gọn linh hoạt, TopNav, responsive drawer mobile, context validation banner. | `EXTEND` |
| **Dashboard Nav** | `src/app/layouts/dashboard_layout/components/nav/dashboard_nav.component.ts` | Top Navbar: Breadcrumb động, bộ chọn cửa hàng/merchant, Tree Workspace Switcher modal, quick search (Ctrl+K), notification bell, user profile. | `EXTEND` |
| **Dashboard Sidebar** | `src/app/layouts/dashboard_layout/components/sidebar/dashboard_sidebar.component.ts` | Menu điều hướng phân cấp theo ngữ cảnh Business/Merchant/Store và effective permissions. | `EXTEND` |
| **Navigation SSOT** | `src/app/layouts/dashboard_layout/models/dashboard.navigation.ts` | Single Source of Truth cho toàn bộ menu, routes, breadcrumb, command palette. Đã đăng ký `business` và `policies`. | `EXTEND` |
| **Tree Directory** | `src/app/shared/components/workspace-directory/workspace-directory.component.ts` | Bộ chuyển ngữ cảnh dạng cây: Business Overview, Merchant list, Store list theo quyền truy cập. | `REUSE` |

---

## 3. Core Services & Authorization Layer

| Dịch vụ / Adapter | File thực tế | Trách nhiệm | Trạng thái |
|---|---|---|---|
| **AuthService** | `src/app/core/services/merchants/auth.service.ts` | Quản lý phiên Keycloak, session identity, danh sách Merchant được cấp quyền, chuyển đổi Business mode (`selectBusiness`). | `EXTEND` |
| **AuthorizationFacade** | `src/app/core/authorization/authorization.facade.ts` | Tải và duy trì quyền hiệu lực từ backend (`/api/v1/authorization`), SSE change stream, canAccess check theo route & action. | `EXTEND` |
| **StoreContextService** | `src/app/core/services/merchants/store-context.service.ts` | Quản lý cửa hàng hiện tại, chuyển đổi Store scope / Merchant scope, thông báo phạm vi. | `EXTEND` |
| **WorkspaceRequestContext** | `src/app/core/services/merchants/workspace-request-context.service.ts` | Quản lý merchantId cho HTTP request, kích hoạt `changed` subject để hủy bỏ response context cũ khi chuyển đổi workspace. | `EXTEND` |
| **AuthInterceptor** | `src/app/core/auth.interceptor.ts` | Đính kèm `X-Merchant-Id`, `withCredentials`, chặn response rò rỉ khi đổi context bằng `takeUntil(context.changed)`. | `EXTEND` |
| **ApiService** | `src/app/core/services/systems/api.service.ts` | Tầng Data Layer chuẩn: `get`, `post`, `put`, `patch`, `delete`, log chẩn đoán, không tự bắn Toast. | `KEEP` |
| **PolicyService** | `src/app/core/services/policies/policy.service.ts` | Tích hợp toàn diện 33 endpoint Policy Manager REST API (search, detail, versioning, draft, approval, assignment, simulation). | `CREATE` |

---

## 4. Feature Modules Inventory

| Phân hệ / Feature | Thư mục thực tế | Trạng thái hiện tại | Hành động áp dụng |
|---|---|---|---|
| **Business Workspace** | `src/app/features/dashboard/pages/business/` | Trang tổng quan Business: danh mục doanh nghiệp, quản lý quyền hạn tập trung, liên kết drill-down. | `EXTEND` |
| **Policy Manager** | `src/app/features/dashboard/pages/policies/` | Giao diện hoàn chỉnh PM-01 đến PM-15: Danh sách chính sách, Chi tiết, Soạn thảo bản nháp có kiểu, Phê duyệt, Phân phối Store, Audit Trail, Mô phỏng Dry-run. | `CREATE` |
| **Catalog & Products** | `src/app/features/dashboard/pages/products/` | Product list, category tree, pricing hub, import reports, product template adoption. | `KEEP / REUSE` |
| **Inventory & Warehouse** | `src/app/features/dashboard/pages/products/pages/inventory-list/` | Quản lý tồn kho theo Store, nhập kho (receipt), điều chuyển (transfer), lot management. | `KEEP / REUSE` |
| **POS & Orders** | `src/app/features/dashboard/pages/orders/` | Order list, order create (POS), order cancel, sales return management. | `KEEP / REUSE` |
| **Finance & Settlements** | `src/app/features/dashboard/pages/settlements/` | Money overview, PayOS config, Bank POS, Ledger history, Cash shifts, Reconciliation, Draft tax data. | `KEEP / REUSE` |
| **Stores Management** | `src/app/features/dashboard/pages/stores/` | Store list, tạo điểm bán, cấu hình chi nhánh. | `KEEP / REUSE` |
| **Staff & Roles** | `src/app/features/dashboard/pages/staff/` | Staff directory, lời mời nhân viên, role management matrix. | `KEEP / REUSE` |
| **Setup Wizard** | `src/app/features/setup_wizard/` | Quy trình KYC / Onboarding doanh nghiệp và cửa hàng ban đầu. | `KEEP` |
