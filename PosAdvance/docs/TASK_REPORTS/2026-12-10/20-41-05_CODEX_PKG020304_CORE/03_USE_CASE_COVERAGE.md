# Use case coverage

Phân loại theo source đã kiểm tra; mọi ca đều cần integration/security test. Không phải PASS. COM-02 đến COM-05 thuộc gói Scheduler/Notification/Workflow sau.

| UC | Trạng thái | Evidence | Chưa hoàn thành / kiểm thử |
| --- | --- | --- | --- |
| MEM-01 — getMe | PARTIAL / VERIFY | `MemberOnboardingService.currentSession` | Keycloak live đã nối; pending/expired/new context chưa đầy đủ; test chưa chạy |
| MEM-02 — Tạo Member | PARTIAL / VERIFY | `MemberWriteApiImpl.resolveVerifiedIdentity` | bootstrap cũ; identity và migration cần đối chiếu; test chưa chạy |
| MEM-03 — Cập nhật Member | PARTIAL / VERIFY | `MemberWriteApi / MemberController` | cần kiểm tra contract, nhánh và audit; test chưa chạy |
| MEM-04 — Chi tiết Member | PARTIAL / VERIFY | `MemberQueryApi` | chưa xác nhận nhánh/cross-tenant; test chưa chạy |
| MEM-05 — Khóa/mở khóa | PARTIAL / VERIFY | `Membership status services` | bulk, lý do khóa và transaction chưa chứng minh; test chưa chạy |
| MEM-06 — Setup Wizard | PARTIAL / VERIFY | `MerchantOperatorRegistrationService.registerWizardOwner` | legacy assignment; owner role và history mới chưa có; test chưa chạy |
| MEM-07 — Upgrade Group | PARTIAL / VERIFY | `GroupQueryApi` | Group write, Owner role và chuyển ownership chưa có; test chưa chạy |
| MEM-08 — joinWorking | PARTIAL / VERIFY | `MerchantAssignmentWriteApiImpl / StoreAssignmentApiImpl` | chưa MemberWorkingContext nguồn duy nhất; test chưa chạy |
| MEM-09 — activateWorking | PARTIAL / VERIFY | `MemberContextApiImpl` | chưa capability mới; test chưa chạy |
| MEM-10 — Kết thúc/hết hạn | PARTIAL / VERIFY | `MerchantAssignmentWriteApiImpl / StoreAssignmentApiImpl` | cần cutover history và concurrency; test chưa chạy |
| MEM-11 — Đổi Role | PARTIAL / VERIFY | `MemberRoleWriteApiImpl` | đã thêm guard member INACTIVE; chưa authoritative working context / history mới; test chưa chạy |
| MEM-12 — Thời gian làm việc | PARTIAL / VERIFY | `WorkTermDates / WorkTerm` | mô hình cũ; policy mới chưa tích hợp; test chưa chạy |
| MEM-13 — Danh sách công việc | PARTIAL / VERIFY | `MemberContextApiImpl` | nhánh và pagination mới chưa hoàn thiện; test chưa chạy |
| MEM-14 — Lịch sử làm việc | PARTIAL / VERIFY | `MemberController work-history` | chưa history snapshot mới / phân quyền nhánh; test chưa chạy |
| AUTH-01 — Tạo Role | BLOCKED | `BusinessRoleManagementService.create` | BLOCKED delegation; test chưa chạy |
| AUTH-02 — Copy Role | BLOCKED | `BusinessRoleManagementService.copyTemplate` | BLOCKED delegation; không tự chuyển Member; test chưa chạy |
| AUTH-03 — Danh sách Role | PARTIAL / VERIFY | `BusinessRoleQueryApiImpl` | chưa Role Pool Group; test chưa chạy |
| AUTH-04 — Metadata Role | PARTIAL / VERIFY | `BusinessRoleManagementService.update` | metadata cũ; cấm thay tập permission; test chưa chạy |
| AUTH-05 — Thống kê tác động | PARTIAL / VERIFY | `MemberRoleImpactApiImpl` | chưa authoritative working context; test chưa chạy |
| AUTH-06 — Ngừng/kích hoạt Role | PARTIAL / VERIFY | `BusinessRoleManagementService.changeStatus` | ngừng bị chặn; thiếu dependency và quy trình thay thế; test chưa chạy |
| AUTH-07 — Chuyển ownership | PARTIAL / VERIFY | `MerchantRolesAssignment` | thiếu ownerScope / Group và upgrade transaction; test chưa chạy |
| AUTH-08 — Permission directory | PARTIAL / VERIFY | `PermissionQueryApiImpl.search` | SYSTEM/GROUP mapping chưa có; test chưa chạy |
| AUTH-09 — Role–Permission | PARTIAL / VERIFY | `RolePermissionsAssignment` | đã chặn update trực tiếp; chưa copy-on-write hoàn chỉnh; test chưa chạy |
| AUTH-10 — Authorization | PARTIAL / VERIFY | `AuthorizationApiImpl / PermissionAspect` | legacy scope, working context / branch / locks chưa cutover; test chưa chạy |
| MER-01 — Tạo Merchant | PARTIAL / VERIFY | `MerchantOperatorRegistrationService` | setup cũ; second merchant / Group chưa hoàn thiện; test chưa chạy |
| MER-02 — Sửa Merchant | PARTIAL / VERIFY | `MerchantWriteApiImpl` | scope/branch và transaction cần review; test chưa chạy |
| MER-03 — Danh sách Merchant | PARTIAL / VERIFY | `MerchantQueryApiImpl` | chưa Group branch; test chưa chạy |
| MER-04 — Trạng thái Merchant | PARTIAL / VERIFY | `MerchantWriteApiImpl` | lifecycle và các phụ thuộc cần review; test chưa chạy |
| MER-05 — Merchant–Store | PARTIAL / VERIFY | `MerchantStoreAssignmentService` | DB uniqueness và locking chưa xác minh; test chưa chạy |
| MER-06 — Group–Merchant | PARTIAL / VERIFY | `MerchantGroupAssignment` | thiếu status lifecycle/consent an toàn; test chưa chạy |
| STO-01 — Tạo Store | PARTIAL / VERIFY | `StoreWriteApiImpl` | xác minh caller / binding / concurrency; test chưa chạy |
| STO-02 — Sửa Store | PARTIAL / VERIFY | `StoreWriteApiImpl` | đối chiếu branch mới; test chưa chạy |
| STO-03 — Tìm Store | PARTIAL / VERIFY | `StoreQueryService` | filter trước count chưa xác nhận; test chưa chạy |
| STO-04 — Trạng thái Store | PARTIAL / VERIFY | `StoreWriteApiImpl` | transaction / dependencies cần review; test chưa chạy |
| GRP-01 — Tạo Group | PARTIAL / VERIFY | `Group entity` | chưa Group write và transaction upgrade; test chưa chạy |
| GRP-02 — Sửa Group | PARTIAL / VERIFY | `Group entity` | chưa write; test chưa chạy |
| GRP-03 — Truy vấn Group | PARTIAL / VERIFY | `GroupQueryApiImpl.findByIds` | query nội bộ theo lô đã thêm; chưa auth branch; test chưa chạy |
| GRP-04 — Trạng thái Group | PARTIAL / VERIFY | `Group entity` | thiếu status, lifecycle; test chưa chạy |
| COM-01 — Organization branch | PARTIAL / VERIFY | `WorkspaceAccessApi` | chưa Group / ownership branch; test chưa chạy |
| COM-06 — Lock và transaction | PARTIAL / VERIFY | `AuthorizationFenceApi / NativeIdentityFence` | khóa mô hình mới chưa có; test chưa chạy |
| COM-07 — Identity live | PARTIAL / VERIFY | `InvitationIdentityProviderImpl.currentVerified` | cần verify Keycloak, realm và timeout; test chưa chạy |
