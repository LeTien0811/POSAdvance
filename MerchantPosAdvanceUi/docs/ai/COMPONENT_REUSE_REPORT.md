# ♻️ FINPOS DASHBOARD : COMPONENT REUSE REPORT

> **Nguyên tắc thực thi:** REUSE FIRST — EXTEND SECOND — CREATE LAST.  
> Báo cáo ghi nhận chi tiết hiện trạng tái sử dụng thành phần trong quá trình nâng cấp hệ thống.

---

## 1. Bảng kiểm kê hành động thành phần (Component / Service Action Log)

| Component / Service | Vị trí source | Action | Được sử dụng bởi | Lý do & Minh chứng |
|---|---|---|---|---|
| **ApiService** | `src/app/core/services/systems/api.service.ts` | `KEEP` | Tất cả Data Services & PolicyService | Data Layer chuẩn của dự án; tái sử dụng toàn bộ hàm `get`, `post`, `put`, `patch`, `delete`. Không tạo thêm HTTP client mới. |
| **AuthService** | `src/app/core/services/merchants/auth.service.ts` | `EXTEND` | `DashboardNavComponent`, `BusinessPage`, `WorkspaceDirectoryComponent` | Mở rộng tính năng `selectBusiness()` để chuyển sang ngữ cảnh Business Workspace mà không tạo Auth service thứ hai. |
| **AuthorizationFacade** | `src/app/core/authorization/authorization.facade.ts` | `EXTEND` | Layout Shell, Guards, Policy pages | Mở rộng quyền hiệu lực, hỗ trợ `POLICY_MANAGE`, `POLICY_APPROVE`, `POLICY_ASSIGN` và landing route theo Business mode. |
| **StoreContextService** | `src/app/core/services/merchants/store-context.service.ts` | `EXTEND` | Nav, Policy Detail, Store Selector | Quản lý store hiện tại, kiểm tra quyền chuyển đổi cửa hàng, thông báo scope. |
| **WorkspaceRequestContext** | `src/app/core/services/merchants/workspace-request-context.service.ts` | `EXTEND` | `AuthInterceptor`, API clients | Quản lý và hủy các request dở dang khi đổi Tenant bằng `changed` Subject. |
| **WorkspaceDirectoryComponent** | `src/app/shared/components/workspace-directory/` | `REUSE / EXTEND` | `BusinessPage`, `DashboardNavComponent` | Tái sử dụng cây thư mục doanh nghiệp & cửa hàng; bổ sung nút chuyển nhanh sang Business Overview. |
| **SearchBarComponent** | `src/app/shared/components/search-bar/` | `REUSE` | `PolicyListPage`, `ProductListPage`, `StoreListPage` | Tái sử dụng component tìm kiếm chuẩn WCAG 2.2 có debounce, không tạo search bar riêng. |
| **AppModalComponent** | `src/app/shared/components/app-modal/` | `REUSE` | `WorkspaceDirectoryComponent` | Tái sử dụng component modal xác nhận chuyển đổi ngữ cảnh. |
| **FinposCardComponent** | `src/app/shared/components/finpos-card/` | `REUSE` | Overview, Business, Reports | Card hiển thị dữ liệu chuẩn đạt WCAG 2.2 AA. |
| **PrimeTableAdapter** | `src/app/shared/utils/prime-table.adapter.ts` | `REUSE` | `PolicyListPage`, `StoreListPage`, `InventoryListPage` | Adapter chuẩn chuyển đổi `TableLazyLoadEvent` sang `PageQuery` và `PageResult`. |
| **PrimeNG `<p-table>`** | `primeng/table` | `REUSE` | `PolicyListPage`, `PolicyDetailPage` | Tuân thủ tuyệt đối quy tắc cấm sinh thẻ `<table>` trần. Sử dụng phân trang lười `[lazy]="true"`, `[paginator]="true"`, `[rowHover]="true"`. |
| **PrimeNG `<p-dialog>`** | `primeng/dialog` | `REUSE` | `PolicyCreateModalComponent`, `PolicyDetailPage`, `DashboardNavComponent` | Tái sử dụng modal dialog chuẩn của PrimeNG Aura, có backdrop, focus trapping. |
| **PrimeNG `<p-tag>`** | `primeng/tag` | `REUSE` | Policy lists, Detail pages | Hiển thị badge trạng thái nghiệp vụ (PUBLISHED, DRAFT, PENDING, APPROVED). |
| **PrimeNG `<p-skeleton>`** | `primeng/skeleton` | `REUSE` | Policy list, Detail, Modals | Thực thi trạng thái Loading của vòng đời 4 trạng thái, không dùng spinner che khuất UI. |
| **PolicyService** | `src/app/core/services/policies/policy.service.ts` | `CREATE` | `PolicyListPage`, `PolicyDetailPage`, `PolicyCreateModalComponent` | **Lý do tạo mới:** Chưa có service nào giao tiếp với `/api/v1/policies/*` trong frontend dù backend đã có 6 REST Controller đầy đủ. Tái sử dụng `ApiService` bên dưới. |
| **Policy Models** | `src/app/core/models/policy.model.ts` | `CREATE` | PolicyService & Policy Components | **Lý do tạo mới:** Khai báo kiểu dữ liệu khớp 100% với Spring Boot DTOs (`PolicyCatalogModels`, `PolicyAssignmentResponse`, etc.). Không dùng `any`. |
| **PolicyListPage** | `src/app/features/dashboard/pages/policies/pages/policy-list/` | `CREATE` | Route `/dashboard/policies/list` | **Lý do tạo mới:** Blueprint PM-01 yêu cầu màn hình danh mục quy tắc vận hành; trước đó chưa tồn tại trong codebase. |
| **PolicyDetailPage** | `src/app/features/dashboard/pages/policies/pages/policy-detail/` | `CREATE` | Route `/dashboard/policies/:id` | **Lý do tạo mới:** Màn hình trung tâm quản trị phiên bản (PM-02, PM-03, PM-05, PM-06, PM-07, PM-10). |
| **PolicyCreateModalComponent** | `src/app/features/dashboard/pages/policies/components/policy-create-modal/` | `CREATE` | `PolicyListPage` | **Lý do tạo mới:** Soạn thảo chính sách và tham số động theo `ParameterSchemaResponse` (PM-13). |

---

## 2. Đánh giá tuân thủ quy tắc chống trùng lặp

1. **Không tạo duplicate HTTP Client:** Toàn bộ API calls đều đi qua `ApiService` hiện hữu.
2. **Không tạo hệ thống Authentication mới:** Dùng tiếp `AuthService` với cookie session OIDC.
3. **Không tạo hệ thống Context thứ hai:** Mở rộng trên `StoreContextService` và `WorkspaceRequestContext`.
4. **Không tạo bảng table HTML thô:** 100% danh sách sử dụng `<p-table>` với `PrimeTableAdapter`.
5. **Không tạo trùng route:** Mọi route mới đều được khai báo tập trung tại `app.routes.ts` và khớp SSOT `dashboard.navigation.ts`.
