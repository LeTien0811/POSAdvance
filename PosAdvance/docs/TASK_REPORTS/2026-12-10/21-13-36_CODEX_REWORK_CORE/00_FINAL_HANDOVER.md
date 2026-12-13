# REWORK PKG-02-03-04 — Bàn giao

- Task ID: `21-13-36_CODEX_REWORK_CORE`; Agent: Codex.
- Task name: Rework Core Business & Authorization Foundation.
- Start: 2026-12-10 21:13:36; end: 2026-12-10 21:20:48 +0700; timezone Asia/Ho_Chi_Minh.
- Repository: `/home/vance/Documents/PosAdvanceSource/fix/PosAdvance`; branch: `main`; baseline HEAD: `c5dc669abaccaf885f165c76f18215bdbcaded45`.
- Previous tasks: `20-10-11_CODEX_PKG01_COMMON_SECURITY`, `20-41-05_CODEX_PKG020304_CORE`.
- Scope: Group, Merchant, Store, Membership, Authorization, Context, Onboarding, SQL cutover. Overall **PARTIAL / BLOCKED_DEPENDENCY**, chờ Owner review; không tuyên bố hoàn tất package.

## Kết quả thực tế

**Authorization — PARTIAL:** Bỏ `ROLE_DELEGATION_POLICY_UNAVAILABLE`. Merchant độc lập có thể tạo Role trong scope cho phép theo RbacPolicy; sửa tập Permission Initial/Custom Role tạo bản sao, giữ bản gốc, không tự chuyển Member. Xác minh ROLE_MANAGEMENT, permission ACTIVE/scope, khóa, audit và từ chối chỉnh Role của chính actor. Chặn mã Owner/Admin được bảo vệ. Role của Merchant đã có Group hoặc actor BUSINESS hiện trả `GROUP_ROLE_POOL_UNAVAILABLE` vì chưa xác minh Group Owner Pool. Retirement vẫn bị chặn `ROLE_RETIREMENT_DEPENDENCIES_UNAVAILABLE`. Chưa hoàn thiện Role Pool/ownership mới, phân loại Permission hệ thống đặc biệt hoặc chứng minh tenant/concurrency.

**Merchant — PARTIAL:** `MerchantQueryApi.findGroupId` đọc binding đã phê duyệt để tránh ghi nhầm Role về Merchant thuộc Group. Schema binding hiện không có status; không chứng minh được active lifecycle. Constructor implementation thay đổi, caller test cần kiểm tra compile.

**Membership — PARTIAL:** Tạo JPA `MemberWorkingContext`, `MemberWorkingHistory`, repository chỉ đọc/khóa. Chuẩn bị partial unique index cho một PENDING/WORKING, history append-only và snapshots có Group/Merchant/Store. Chưa có writer/API, chưa gắn Role thực tế, chưa tích hợp MemberContext, getMe hay bootstrap, chưa giữ history cùng mutation. Các bảng staging không được dùng làm nguồn cấp quyền thứ hai. Unique index chỉ bảo vệ bảng mới, không ràng buộc legacy.

**Group/Store/Onboarding/CurrentActorContext — BLOCKED_DEPENDENCY / PARTIAL:** Không triển khai Group Write/Upgrade, branch Group, MemberWorking cutover, RequirePermission theo context mới, setup mới hoặc Role maintenance. Nguồn cũ và writer cũ còn hoạt động; không coi invariant một vị trí hoặc xác thực kỳ hạn đã được bảo vệ toàn hệ thống.

## Kiến trúc và luồng đọc

Trước/sau: legacy assignment + Member–Role + WorkTerm vẫn là nguồn runtime. Bảng mới và migration là cấu trúc chuẩn bị, **không phải cutover**. Role entry point `BusinessRoleController.create/update` → `BusinessRoleManagementService.create/updateBusinessRole` → `lockActor`/`RbacPolicy`/repository → Role + links + audit; `updateBusinessRole` → `permissionSetChanged` → `copyRole` khi thay tập quyền. Kiểm tra Owner pool hiện chỉ hỗ trợ Merchant độc lập. Đọc `RbacPolicy` và `BusinessRoleManagementService` để sửa policy; `MemberWorkingContext`, `MemberWorkingHistory` và migration để phát triển luồng mới.

Kỹ thuật cần thiết: PostgreSQL partial unique index chặn hai slot hiện hành trong bảng mới; pessimistic locks/version giữ consistency Role; trigger history từ chối UPDATE/DELETE. Các bảo đảm này **chưa được thực thi hoặc kiểm thử**. Có thể đơn giản hóa phần legacy sau khi chuyển toàn bộ readers/writers và bảo đảm migration.

## Migration / SQL

`V5_32__member_working_foundation.sql` chỉ là migration source: staging schema, constraint status/scope/type/date, một slot, indexes và trigger append-only. Không backfill, xóa legacy hay đoán thời hạn/provenance. `sql/pre_cutover_diagnostics.sql` gồm đề xuất query read-only, chưa chạy. `application.yaml` hiện `spring.flyway.enabled=false`, `ddl-auto=update`: Hibernate có thể tự tạo bảng thiếu partial index và trigger. Không khởi chạy application hoặc dựa vào schema tạo tự động; cần đối chiếu schema thực tế và thứ tự migration trước cutover. Nếu bảng tồn tại trước migration thì DDL có thể lỗi. Kiểu/FK và version cần review trên DB sandbox được phép.

Cutover cần: kiểm kê/mapping legacy bằng bằng chứng; xử lý trùng PENDING/WORKING, Store parent, thiếu term, role, scope BUSINESS và dữ liệu xung đột; migration + reconciliation; đổi atomically toàn bộ writer/reader và auth sang nguồn mới; giữ lịch sử cũ; backup/rollback được phê duyệt. Không tự chọn một record mơ hồ.

## Security / concurrency

Role delegation được chốt cho phép cấp permission trong scope dù actor không sở hữu; không hỏi lại. `ROLE_MANAGEMENT` hiện là action create/copy và status trong source, không được suy các quyền tách biệt khác. Còn cần thiết kế Group branch/owner pool, lock ordering xuyên writer, authorization theo term/timezone, invalidation, role protected permission, lịch sử và chống escalation gián tiếp. `MemberWorkingContextRepository` chưa có writer để tránh hai nguồn sự thật ghi độc lập. DDL và current legacy không đảm bảo đồng bộ khi cắt chuyển. PKG-01: cookie/CSRF, audience, Redis, trusted proxy, Keycloak timeout và Flyway repair còn là việc deployment review, không được xem là đã sửa.

## 38 use case + 3 COM — đối chiếu theo nguồn có sẵn

`PARTIAL` là source một phần, không phải PASS; evidence và các mục chưa cập nhật xem báo cáo task trước `03_USE_CASE_COVERAGE.md`. Không có use case nào được tuyên bố end-to-end hoàn tất trong task này.

| UC | Trạng thái | Evidence | Phần còn lại |
| --- | --- | --- | --- |
| MEM-01 — getMe | PARTIAL / VERIFY | `MemberOnboardingService.currentSession` | Keycloak live đã nối; pending/expired/new context chưa đầy đủ; test chưa chạy |
| MEM-02 — Tạo Member | PARTIAL / VERIFY | `MemberWriteApiImpl.resolveVerifiedIdentity` | bootstrap cũ; identity và migration cần đối chiếu; test chưa chạy |
| MEM-03 — Cập nhật Member | PARTIAL / VERIFY | `MemberWriteApi / MemberController` | cần kiểm tra contract, nhánh và audit; test chưa chạy |
| MEM-04 — Chi tiết Member | PARTIAL / VERIFY | `MemberQueryApi` | chưa xác nhận nhánh/cross-tenant; test chưa chạy |
| MEM-05 — Khóa/mở khóa | PARTIAL / VERIFY | `Membership status services` | bulk, lý do khóa và transaction chưa chứng minh; test chưa chạy |
| MEM-06 — Setup Wizard | PARTIAL / VERIFY | `MerchantOperatorRegistrationService.registerWizardOwner` | legacy assignment; owner role và history mới chưa có; test chưa chạy |
| MEM-07 — Upgrade Group | PARTIAL / VERIFY | `GroupQueryApi` | Group write, Owner role và chuyển ownership chưa có; test chưa chạy |
| MEM-08 — joinWorking | PARTIAL | `MerchantAssignmentWriteApiImpl / StoreAssignmentApiImpl` | Đã thêm entity/repository + unique index staging; chưa nối joinWorking/cutover; chưa chạy test |
| MEM-09 — activateWorking | PARTIAL | `MemberContextApiImpl` | Entity staging có trạng thái; activation/scheduler chưa nối; chưa chạy test |
| MEM-10 — Kết thúc/hết hạn | PARTIAL | `MerchantAssignmentWriteApiImpl / StoreAssignmentApiImpl` | Entity + history staging; lifecycle/transaction chưa nối; chưa chạy test |
| MEM-11 — Đổi Role | PARTIAL | `MemberRoleWriteApiImpl` | Guard INACTIVE cũ; chưa đổi roleId trực tiếp hoặc ghi history mới; chưa chạy test |
| MEM-12 — Thời gian làm việc | PARTIAL | `WorkTermDates / WorkTerm` | Field LocalDate/timezone staging; writer chưa nối; chưa chạy test |
| MEM-13 — Danh sách công việc | PARTIAL | `MemberContextApiImpl` | Repository đọc staging; chưa có API, branch hoặc context nguồn mới; chưa chạy test |
| MEM-14 — Lịch sử làm việc | PARTIAL | `MemberController work-history` | Entity/repository history staging; thiếu writer atomic và access policy; chưa chạy test |
| AUTH-01 — Tạo Role | PARTIAL | `BusinessRoleManagementService.create` | Tạo Role cho Merchant độc lập theo scope hiện tại; Group Pool chưa nối; chưa chạy test |
| AUTH-02 — Copy Role | PARTIAL | `BusinessRoleManagementService.copyTemplate` | Copy Role mẫu/custom cho Merchant độc lập; giữ source, không chuyển Member; chưa chạy test |
| AUTH-03 — Danh sách Role | PARTIAL | `BusinessRoleQueryApiImpl` | Đã mở rộng danh sách role đặc biệt bị bảo vệ; Group Pool chưa nối; chưa chạy test |
| AUTH-04 — Metadata Role | PARTIAL | `BusinessRoleManagementService.update` | Metadata giữ quyền cũ; thay permission chuyển sang copy cho Merchant độc lập; chưa chạy test |
| AUTH-05 — Thống kê tác động | PARTIAL / VERIFY | `MemberRoleImpactApiImpl` | chưa authoritative working context; test chưa chạy |
| AUTH-06 — Ngừng/kích hoạt Role | PARTIAL | `BusinessRoleManagementService.changeStatus` | Retirement tiếp tục chặn khi Invitation/Renewal chưa kiểm tra đủ; chưa chạy test |
| AUTH-07 — Chuyển ownership | PARTIAL / VERIFY | `MerchantRolesAssignment` | thiếu ownerScope / Group và upgrade transaction; test chưa chạy |
| AUTH-08 — Permission directory | PARTIAL / VERIFY | `PermissionQueryApiImpl.search` | SYSTEM/GROUP mapping chưa có; test chưa chạy |
| AUTH-09 — Role–Permission | PARTIAL / VERIFY | `RolePermissionsAssignment` | đã chặn update trực tiếp; chưa copy-on-write hoàn chỉnh; test chưa chạy |
| AUTH-10 — Authorization | PARTIAL / VERIFY | `AuthorizationApiImpl / PermissionAspect` | legacy scope, working context / branch / locks chưa cutover; test chưa chạy |
| MER-01 — Tạo Merchant | PARTIAL / VERIFY | `MerchantOperatorRegistrationService` | setup cũ; second merchant / Group chưa hoàn thiện; test chưa chạy |
| MER-02 — Sửa Merchant | PARTIAL / VERIFY | `MerchantWriteApiImpl` | scope/branch và transaction cần review; test chưa chạy |
| MER-03 — Danh sách Merchant | PARTIAL / VERIFY | `MerchantQueryApiImpl` | chưa Group branch; test chưa chạy |
| MER-04 — Trạng thái Merchant | PARTIAL / VERIFY | `MerchantWriteApiImpl` | lifecycle và các phụ thuộc cần review; test chưa chạy |
| MER-05 — Merchant–Store | PARTIAL / VERIFY | `MerchantStoreAssignmentService` | DB uniqueness và locking chưa xác minh; test chưa chạy |
| MER-06 — Group–Merchant | PARTIAL | `MerchantGroupAssignment` | findGroupId đọc liên kết đã có; status/consent lifecycle chưa hoàn thiện; chưa chạy test |
| STO-01 — Tạo Store | PARTIAL / VERIFY | `StoreWriteApiImpl` | xác minh caller / binding / concurrency; test chưa chạy |
| STO-02 — Sửa Store | PARTIAL / VERIFY | `StoreWriteApiImpl` | đối chiếu branch mới; test chưa chạy |
| STO-03 — Tìm Store | PARTIAL / VERIFY | `StoreQueryService` | filter trước count chưa xác nhận; test chưa chạy |
| STO-04 — Trạng thái Store | PARTIAL / VERIFY | `StoreWriteApiImpl` | transaction / dependencies cần review; test chưa chạy |
| GRP-01 — Tạo Group | PARTIAL / VERIFY | `Group entity` | chưa Group write và transaction upgrade; test chưa chạy |
| GRP-02 — Sửa Group | PARTIAL / VERIFY | `Group entity` | chưa write; test chưa chạy |
| GRP-03 — Truy vấn Group | PARTIAL / VERIFY | `GroupQueryApiImpl.findByIds` | query nội bộ theo lô đã thêm; chưa auth branch; test chưa chạy |
| GRP-04 — Trạng thái Group | PARTIAL / VERIFY | `Group entity` | thiếu status, lifecycle; test chưa chạy |
| COM-01 — Organization branch | PARTIAL | `WorkspaceAccessApi` | MerchantQueryApi.findGroupId hỗ trợ nhận biết Group; branch chưa hoàn thiện; chưa chạy test |
| COM-06 — Lock và transaction | PARTIAL / VERIFY | `AuthorizationFenceApi / NativeIdentityFence` | khóa mô hình mới chưa có; test chưa chạy |
| COM-07 — Identity live | PARTIAL / VERIFY | `InvitationIdentityProviderImpl.currentVerified` | cần verify Keycloak, realm và timeout; test chưa chạy |

## Kiểm thử / readiness

Thêm test source `RbacScopeDelegationTest` cho delegation theo scope, no self-assign; **không chạy**. Build: NOT RUN; Test: NOT RUN; Runtime/Keycloak: NOT RUN; SQL/Flyway: NOT EXECUTED. `git diff --check` chỉ với các path đã chỉ định không có output, nhưng source đa phần untracked nên không chứng minh sạch diff hoặc compile. Cần test sandbox: PostgreSQL concurrent slot, history rollback, stale authority, actor cross-tenant, group pool, copy atomic/no transfer, scope và seed, live identity.

Next package **BLOCKED**: hoàn thiện Organization Branch và Group Owner Pool, writer/current WorkingContext + history/lock, cutover + compatibility, RequirePermission theo model mới, setup/upgrade; sau đó mới nối Invitation, Renewal, Scheduler và kiểm thử được phê duyệt. Notion tracker đã thêm mục rework, giữ lịch sử; review/test chưa chạy.
