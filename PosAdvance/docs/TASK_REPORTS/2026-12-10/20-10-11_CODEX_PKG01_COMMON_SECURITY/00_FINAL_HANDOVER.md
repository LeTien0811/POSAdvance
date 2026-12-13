# PKG-01 — Common & Security Foundation

- Task ID: 20-10-11_CODEX_PKG01_COMMON_SECURITY
- Agent: Codex; bắt đầu: 2026-12-10 20:10:11; kết thúc: 2026-12-10 20:15:34 +07; timezone: Asia/Ho_Chi_Minh.
- Repository: `/home/vance/Documents/PosAdvanceSource/fix/PosAdvance`; branch: `main`; baseline HEAD: `c5dc669abaccaf885f165c76f18215bdbcaded45`.
- Tham chiếu trước: thiết kế mới trên Notion `432185022afc80ca8f8fdec7a721bc7b`, tracker `430185022afc80528c15d1243fe575ce`. Các quyết định/nhật ký cũ chỉ có giá trị khi không mâu thuẫn thiết kế mới.
- Overall: **BLOCKED_DEPENDENCY / PARTIAL**, cần Owner review. Source cho các sửa đổi độc lập: **SOURCE_IMPLEMENTED**, chưa xác minh. Không khẳng định PKG-01 hoàn chỉnh hoặc sẵn sàng triển khai.

## A. Executive Summary

Chuẩn hóa một phần xác thực, lỗi 401/403, cache context theo request, contract permission và rate limit. Context mới, nhánh tổ chức và bảo vệ giao dịch theo MemberWorkingContext chưa thể hoàn tất khi nguồn dữ liệu và contract PKG-02/03 chưa có. Không tạo implementation giả hoặc fallback ALLOW. Đã ghi nối tiếp tracker Notion; chưa có review của Owner.

## B. Source Before Implementation

`SecurityUtils` từng trả raw token từ header/cookie khi không có principal đã xác thực, và báo 403 nếu thiếu JWT. Provider mỗi lần resolve context; `PermissionAspect` và Authorization gọi provider riêng. Annotation dùng danh sách action ngăn cách dấu phẩy theo ANY; global handler có thể biến Spring AccessDeniedException thành 500. RateLimit dùng timestamp giây làm cả điểm và member Redis, nhiều request trong một giây chỉ tính một; Redis lỗi thì bỏ qua giới hạn. SecurityConfig có cookie bearer và CSRF disabled.

## C. Source Inventory

Bảng sau liệt kê toàn bộ 44 file Common tìm thấy; KEEP / VERIFY nghĩa là giữ nguyên, vẫn cần review tích hợp và runtime, không phải chứng nhận đúng. Không có Entity/Repository JPA nằm dưới Common. Không có thành phần bị REMOVE/REPLACE; không tạo class production mới.

| File | Phân loại |
| --- | --- |
| `common/config/FlywayConfig.java` | KEEP / VERIFY |
| `common/config/JacksonConfig.java` | KEEP / VERIFY |
| `common/config/KeycloakAdminConfig.java` | KEEP / VERIFY |
| `common/context/ApprovedExecutionActorApi.java` | KEEP / VERIFY |
| `common/context/AuthenticatedIdentity.java` | KEEP / VERIFY |
| `common/context/CurrentActorContext.java` | KEEP / VERIFY |
| `common/context/CurrentActorContextProvider.java` | REFACTOR |
| `common/context/InvitationIdentityProvider.java` | KEEP / VERIFY |
| `common/context/MembershipDomain.java` | KEEP / VERIFY |
| `common/dto/ApiResponse.java` | KEEP / VERIFY |
| `common/dto/ErrorResponse.java` | KEEP / VERIFY |
| `common/dto/JwtUserInfo.java` | KEEP / VERIFY |
| `common/enums/MembershipScope.java` | KEEP / VERIFY |
| `common/enums/MerchantRolesType.java` | KEEP / VERIFY |
| `common/enums/RoleScope.java` | KEEP / VERIFY |
| `common/enums/StringEnum.java` | KEEP / VERIFY |
| `common/event/NativeStoreIdentityDesiredStateChanged.java` | KEEP / VERIFY |
| `common/exception/BusinessException.java` | KEEP / VERIFY |
| `common/exception/DataConstraintException.java` | KEEP / VERIFY |
| `common/exception/GlobalExceptionHandler.java` | REFACTOR |
| `common/exception/NotEnoughStockException.java` | KEEP / VERIFY |
| `common/exception/OrderCancellationStockEvidenceMissingException.java` | KEEP / VERIFY |
| `common/exception/PermanentBusinessConflictException.java` | KEEP / VERIFY |
| `common/exception/RateLimitException.java` | KEEP / VERIFY |
| `common/exception/ResourceNotFoundException.java` | KEEP / VERIFY |
| `common/files/SafeXlsx.java` | KEEP / VERIFY |
| `common/ratelimit/RateLimit.java` | KEEP / VERIFY |
| `common/ratelimit/RateLimitAspect.java` | REFACTOR |
| `common/security/RequirePermission.java` | REFACTOR |
| `common/security/SecurityUtils.java` | REFACTOR |
| `common/security/TrustedMachineCaller.java` | KEEP / VERIFY |
| `common/spi/AuthorizationFenceApi.java` | KEEP / VERIFY |
| `common/spi/IdentityRoleOutboxPort.java` | KEEP / VERIFY |
| `common/spi/NativeIdentityFenceApi.java` | KEEP / VERIFY |
| `common/spi/ScopedPermissionApi.java` | KEEP / VERIFY |
| `common/spi/StaffRolePort.java` | KEEP / VERIFY |
| `common/spi/dto/AssignableRoleDto.java` | KEEP / VERIFY |
| `common/spi/dto/MembershipRoleLabelDto.java` | KEEP / VERIFY |
| `common/spi/dto/PermissionSummaryDto.java` | KEEP / VERIFY |
| `common/spi/dto/StaffAuthorizationDto.java` | KEEP / VERIFY |
| `common/utils/CleanNewEntityUtils.java` | KEEP / VERIFY |
| `common/utils/EnumUtils.java` | KEEP / VERIFY |
| `common/utils/ManagePage.java` | KEEP / VERIFY |
| `common/utils/UuidUtils.java` | KEEP / VERIFY |

Các thành phần liên quan: REFACTOR `iam/internal/CurrentActorContextProviderImpl`; VERIFY `iam/internal/SecurityConfig`, `InvitationIdentityProviderImpl`, `authorization/aspect/PermissionAspect`, `authorization/api/Authorization/AuthorizationApi`, `authorization/internal/service/AuthorizationApiImpl`, `authorization/internal/service/RbacPolicy`, `authorization/api/workspace/WorkspaceAccessApi`, `authorization/internal/service/AuthorizationFenceApiImpl`, `membership/api/MemberContextApi`, `membership/internal/service/MemberContextApiImpl`, `membership/internal/service/member/NativeIdentityFence`, `membership/internal/service/term/WorkTermDates`.

## D. Implementation Details

- `SecurityUtils.getCurrentBearerToken`: chỉ trả token của principal JWT đã xác thực; không đọc raw header/cookie. `requireAuthenticatedJwt`: thiếu principal -> 401 `AUTHENTICATED_IDENTITY_REQUIRED`. `requireVerifiedEmail` vẫn dựa JWT claim, không phải kiểm tra live.
- `CurrentActorContextProvider.current/refresh`: contract snapshot và làm mới. Provider IAM giữ snapshot trên request servlet thông qua private wrapper gắn với cùng Authentication; kiểm JWT issuer/subject và email verified khi tái sử dụng. Không lưu singleton. Workflow vẫn resolve lại từ evidence riêng. `refresh()` xóa snapshot request và resolve lại; chưa có caller dùng hàm mới.
- `RequirePermission`: ghi rõ action comma là ANY, Spring proxy/self-invocation và trách nhiệm resource/transaction. Không thay semantics.
- `GlobalExceptionHandler`: AuthenticationException -> 401, AccessDeniedException -> 403; giữ JSON `status/message/timeStamp/details` và business exception contract cũ.
- `RateLimitAspect`: Redis ZSET dùng UUID riêng cho từng request; null/error/thiếu Redis -> `RATE_LIMIT_UNAVAILABLE` 503 thay vì bypass. Không tin X-Real-IP trực tiếp; request không có JWT dùng remote address. Điều này có thể gom người dùng sau Gateway vào một bucket; cần cấu hình trusted proxy phù hợp trước production.

## E. Architecture After Implementation

Spring Security xác thực JWT -> IAM provider sử dụng Membership API dựng snapshot -> Annotation/Aspect gọi Authorization -> module sở hữu dữ liệu kiểm tra resource và tenant -> các writer dùng fence/kiểm tra lại trong transaction. Common định nghĩa contract và không import entity/repository internal của module nghiệp vụ (kiểm tra import tĩnh); không chứng minh được toàn bộ graph cycle hay runtime.

## F. Authentication and Context Flow

```mermaid
sequenceDiagram
    participant C as Client
    participant S as Spring Security
    participant P as Context Provider
    participant M as Membership API
    participant A as PermissionAspect / Authorization
    participant W as Writer / transaction fence
    C->>S: Request + token
    S->>S: Xác thực JWT theo cấu hình resource server
    S->>P: Principal đã xác thực
    P->>M: Resolve context (lần đầu request)
    M-->>P: Snapshot hiện hành
    P-->>A: Context theo request
    A->>M: Kiểm tra Role và Membership hiện hành
    A-->>W: Cho qua nếu đủ quyền
    W->>M: Khóa và đối chiếu lại khi ghi
```

Workflow dùng ApprovedExecutionActorApi và Membership resolve lại; không mặc định kế thừa request. `PermissionAspect` còn yêu cầu JWT, do đó chưa chứng minh phù hợp mọi workflow nền. Spring AOP không bảo vệ self-invocation/non-proxy. Read cache không thay thế việc xác minh/khóa tại writer; context có thể cũ nếu thay đổi trong request, caller phải refresh hoặc dùng lock.

## G. DTO and Contract Changes

`CurrentActorContextProvider` thêm `refresh()` mặc định fail-closed nếu implementation không hỗ trợ; IAM override để đọc lại (rà các implementation và test ngoài repository). Không đổi `CurrentActorContext`, REST DTO, schema hay error envelope. 401 `AUTHENTICATED_IDENTITY_REQUIRED` nằm ở message của `BusinessException`, status envelope vẫn `BAD_REQ_001`; `AccessDeniedException` status `ACCESS_DENIED`; rate limit lỗi dependency có message `RATE_LIMIT_UNAVAILABLE`, HTTP 503, status envelope `BAD_REQ_001`. Chưa tạo bộ mã lỗi mới; trace ID chưa xác nhận có. Thay đổi 401 và 503 cần UI/client review.

## H. Dependency Impact

Danh sách caller theo tìm kiếm tĩnh tại `evidence/callers.txt` (tên file, không phải chứng nhận từng caller đã được kiểm thử). 171 vị trí annotation được tìm thấy. `CurrentActorContextProviderImpl` là implementation production được tìm thấy; test mock và test constructor cũ cần rà compile; `AuthoritativeActorContextTest` và `NativeStoreRolePolicyContractTest` hiện tham chiếu constructor cũ trong source, chưa chạy compile để xác nhận toàn bộ lỗi. Không đổi module ngoài IAM/Common.

PKG-02: cung cấp Group, Merchant/Store branch/ownership và API kiểm tra binding đáng tin cậy. PKG-03: MemberWorkingContext, current workingId/scope/status/timezone/role, xác minh kỳ hạn và transaction lock. Authorization sau đó phải gắn permission, role ownership, branch và scope mới; không tự map BUSINESS sang GROUP. Candidate scope `SYSTEM/GROUP/MERCHANT/STORE` và scope của Owner là các khái niệm riêng; các enum hiện tại dùng BUSINESS và chưa tương thích. Không đưa các field chưa có nguồn tin cậy vào context như thể đã xác minh.

## I. Security and Concurrency Review

- SecurityConfig chấp nhận bearer từ cookie nhưng tắt CSRF: có nguy cơ CSRF nếu browser gửi cookie; cần kiểm tra thực tế cookie SameSite/Domain, Gateway và luồng trước khi chọn cách sửa. Public `/actuator/**` và `/api/v1/business-activities/**` cần đối chiếu chính sách. Chưa xác nhận audience JWT/cấu hình Keycloak live.
- Provider request snapshot là dữ liệu nội bộ, phải refresh sau mutation và dùng transaction fence khi ghi; chưa kiểm chứng concurrent/session leakage. Authentication thay đổi trong cùng request sẽ fail closed.
- `InvitationIdentityProviderImpl` hiện xác minh email bằng claim, không chứng minh trạng thái live; cần thống nhất luồng nào bắt buộc gọi Keycloak live.
- `AuthorizationFenceApi` công bố thứ tự khóa; implementation dùng transaction MANDATORY. NativeIdentityFence dùng PostgreSQL advisory transaction lock; chưa kiểm tra mọi mutation cùng tuân thủ, không đổi thứ tự khóa.
- `RateLimitAspect` Redis fail closed gây ảnh hưởng khả dụng và cần Redis thực sự được cấu hình; chỉ là bảo vệ bổ sung, không thay thế authorization. Clock lệch giữa instance và proxy IP cần kiểm tra.
- `FlywayConfig` có auto-repair khi validate lỗi nếu bật; chưa thay vì ngoài phạm vi migration, cần review trước khi sử dụng. Không chạy Flyway.

## J. Acceptance Criteria

| Mục | Trạng thái |
| --- | --- |
| Kiểm kê Common | Liệt kê tất cả file; tính đúng đắn từng class còn VERIFY |
| Authentication / 401 / 403 | SOURCE_IMPLEMENTED một phần; chưa runtime |
| Context request / refresh | SOURCE_IMPLEMENTED theo mô hình cũ; chưa đủ mô hình mới, chưa integration |
| Permission semantics | Tài liệu ANY và giới hạn proxy; chưa xác minh toàn bộ caller/transaction |
| Scope / Organization branch | BLOCKED_DEPENDENCY PKG-02/03; enum cũ khác thiết kế mới |
| Transaction / concurrency | Contract cũ giữ nguyên; cần kiểm tra từng writer và mô hình mới |
| Audit / date / pagination | Hạ tầng hiện hữu; audit chưa hợp nhất, `WorkTermDates` dùng ZoneId, `ManagePage` giới hạn 100; chưa chứng minh mọi caller |
| Khả năng rò context / vòng dependency | Không dùng singleton mutable, không import nội bộ từ Common theo tìm kiếm; chưa có test/integration |

## K. Testing Status

**Build: NOT RUN; Test: NOT RUN; Runtime: NOT RUN; SQL/Flyway: NOT EXECUTED.** Không tạo test source. Đề xuất chạy compile/test khi Owner cho phép, rồi test: hai user song song và request reuse/refresh; fake request attribute; đổi JWT giữa request; workflow không HTTP; email claim thiếu; permission ANY, self-invocation và deny; hai request cùng giây, Redis null/lỗi và nhiều instance; AOP/transaction/lock race; cookie/CSRF và cross-tenant. Kiểm tra frontend xử lý 401/403/503. Không tự suy diễn kết quả.

## L. Remaining Issues

1. PKG-01 chưa đủ context logic: working start/end/timezone, group/owner, role/status/permission, evidence; chưa có contract nguồn mới. Không tự gắn null như dữ liệu tin cậy.
2. Hợp đồng nhánh, kiểm tra Group/Role ownership, locking và status/kỳ hạn theo thiết kế mới chưa có. Các bước PKG-02/03 cần hoàn tất trước enforcement; không coi hệ thống đã an toàn production.
3. Thống nhất chính sách CSRF khi cookie bearer dùng trực tiếp; trusted proxy/IP, Redis fail-closed, keycloak live verification, audience và error code chuẩn.
4. RateLimit dùng remoteAddr; nếu sau Gateway, chia bucket theo proxy cho unauthenticated clients. `FlywayConfig` tự repair nếu được bật.
5. Existing source và tests có thể đang dở dang; trạng thái Git nhiều file untracked. Không thể kết luận compile hay hoàn thiện chỉ từ source.

## M. Next Package Readiness

Có thể bắt đầu thiết kế/triển khai PKG-02 song song review foundation, nhưng **chưa đủ điều kiện tuyên bố foundation hoàn tất** hay bật authorization Group mới. PKG-02 cần public branch/binding contract; PKG-03 cần hoàn thiện Membership context/locking, rồi nối lại và kiểm thử tích hợp.
