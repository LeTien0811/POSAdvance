# MEM-06 — Setup Wizard — khởi tạo doanh nghiệp

## Quyết định hiện hành / delta — 12/12/2026

Luồng hiện hành thay thế bước 5–7 và giả định Store tùy chọn: xác nhận ít nhất một chức năng sẵn sàng; tạo Group, Merchant, Store, binding và Owner cấp Group, context/history/config trong transaction nhất quán. Địa chỉ/điện thoại tùy chọn; lỗi rollback, giữ draft UI; retry không tạo trùng. DTO cũ chỉ là baseline, cần khảo sát delta. Xem UC-BCF-01.

Quy tắc hiện hành nằm trực tiếp trong các mục nghiệp vụ bên dưới. Trang 00 chỉ là bản lưu truy vết, không phải tài liệu bắt buộc đọc kèm. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN.

## Tiến độ triển khai — 11/12/2026

**🟢 SOURCE_REPORTED · VERIFY: NOT_RUN**

Setup Wizard bootstrap OWNER và Store binding canonical; review seed và transaction.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; API, DTO, tên lớp và error code đề xuất, chưa kiểm tra source.

## 1. Mục đích nghiệp vụ

Khởi tạo tổ chức cho người dùng đã xác thực, đủ điều kiện tự kinh doanh. Kết quả: Member, Group, Merchant, Store, Owner cấp Group, WorkingContext, cấu hình Group và ít nhất một chức năng sẵn sàng. Không thay thế luồng accept Invitation.

## 2. Ví dụ thực tế

Rollback toàn bộ khi role seed thiếu; hai request wizard không tạo trùng.

## 3. Luồng hoạt động

1. Xác minh IAM subject/email, kiểm tra điều kiện onboarding và khóa identity khi xác nhận.
2. Thu nhận tên, email xác thực, điện thoại tùy chọn; tận dụng dữ liệu IAM. Không yêu cầu CCCD, hồ sơ thuế/ngân hàng nếu chưa cần.
3. Nhập tên Group, chọn Activity; gợi ý Merchant theo tên Group/Activity và Store; mặc định gộp hàng hóa/dịch vụ cùng cơ sở, cho phép tách khi xác nhận. Địa chỉ tùy chọn, không điền giả.
4. Chọn preset hoặc nhu cầu hợp lệ; bắt buộc ít nhất một chức năng sẵn sàng. Phần nâng cao chưa đủ dữ liệu chỉ giữ lựa chọn, chưa hiệu lực.
5. Backend xác minh dữ liệu, không tin scope client; tạo Member nếu cần, Group và Merchant/Store đã xác nhận, binding, Role Owner cấp Group, WorkingContext/history và cấu hình Group qua API module sở hữu.
6. Commit toàn bộ thay đổi DB nhất quán trong một transaction; nếu lỗi rollback, UI giữ nháp để thử lại. Retry không tạo trùng kể cả mất response sau commit.
7. Điều hướng Overview theo View/Action. Tự chọn Merchant/Store duy nhất hợp lệ; nhiều lựa chọn thì cho chọn. Quản trị Group không buộc chọn Store.

## 4. Business Rules

Group luôn tạo ngay từ setup, không upgrade khi Merchant thứ hai. Có ít nhất một Merchant và Store; nhiều Merchant nếu người dùng xác nhận tách hoạt động. Group là nguồn Capability duy nhất. Không hoàn tất khi chưa chọn nhu cầu hoặc chưa có chức năng sẵn sàng. Chức năng chưa setup không được dùng, không khóa chức năng khác. Giữ invariant một slot PENDING/WORKING và kiểm tra actor, Permission, nhánh thực tế. Cookie draft hiện hữu theo Owner báo cáo, cần kiểm tra source; không chứa mật khẩu/token/CCCD/dữ liệu ngân hàng, xóa khi hoàn tất/đăng xuất, tránh dùng chung tài khoản. Rollback DB không tự hoàn tác thao tác IAM/provider ngoài DB.

## 5. Entity

Member, Context, History, Group, Merchant, Store, Assignment, Role; cấu hình Capability thuộc Group; Keycloak. Chỉ module sở hữu được ghi Entity; không xác lập bảng mới tại UC này.

## 6. API

POST /api/v1/memberships/setup. Internal không expose REST. Xác thực và kiểm tra quyền trước mutation.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | Contract logic cần đối chiếu: tên/email xác thực, phone tùy chọn; tên Group, Activity, nhu cầu/preset và dữ liệu setup chức năng; Merchant/Store đã xác nhận, địa chỉ tùy chọn, timezone và thông tin kỹ thuật hiện hữu cần khảo sát. |
| Output | Contract logic: Member, Group, Merchant/Store đã tạo, WorkingContext hợp lệ, nextAction/Overview; View/Action được backend phân giải. Tên field và endpoint cần khảo sát. |
| Error | ErrorResponse(code,message,traceId,details?) |

## 8. Service và Repository

Membership service điều phối Setup Wizard — khởi tạo doanh nghiệp; repository đọc/khóa Context, Member hoặc History tùy luồng; gọi các API phụ thuộc nêu mục 5. Mutation và snapshot cùng transaction; optimistic version/identity fence cho thao tác cạnh tranh.

## 9. Ngoại lệ và kiểm thử

| HTTP / code | Kỳ vọng |
| --- | --- |
| 409 WORKING_CONFLICT | Từ chối an toàn, không ghi dở dang |
| 409 GROUP_REQUIRED | Từ chối an toàn, không ghi dở dang |
| 409 ROLE_INVALID | Từ chối an toàn, không ghi dở dang |
| 400 VALIDATION_ERROR | Từ chối an toàn, không ghi dở dang |

Test chính: rollback khi role seed thiếu; hai request không tạo trùng; thiếu phone/address vẫn setup; không chọn nhu cầu hoặc không có chức năng sẵn sàng bị chặn; chỉ thu chi không tạo Order/kho giả; chọn kho chưa setup chỉ hiển thị hướng dẫn; Owner cấp Group ngay từ đầu. Test bổ sung: actor ngoài nhánh, role không hợp lệ, hai request cạnh tranh và retry (nếu mutation).
## Bổ sung IAM-RBAC-02 ngày 13/12/2026

**APPROVED — IMPLEMENTATION_PENDING.** D03 giữ Group-first canonical cho khách hàng mới. Exact Core role code và readiness provider còn review. Transaction và receipt bao trùm Group/Merchant/Store/binding/work/capability.

[Đặc tả triển khai](../../../../../../../06_TASK_MANAGEMENT/TASK_REPORTS/IAM-RBAC-02/02_CANONICAL_IAM_ARCHITECTURE.md)

## Cập nhật thực thi GRADUATION-10 — 14/12/2026

**VERIFIED_RUNTIME (Local QA & AWS EC2 `be-20261214-rc5` / `fe-20261214-cloud-v3`).**

1. **Setup Wizard đơn giản hóa 3 bước (loại bỏ bước Store bắt buộc riêng):**
   - Bước 1 (*Hệ thống kinh doanh*): tên Group (tùy chọn gợi ý theo tên đơn vị kinh doanh nếu để trống), múi giờ, và nhu cầu vận hành (`SALES` mặc định khuyên dùng, `INVENTORY` tùy chọn, `FINANCE` **không** tự động chọn khi chưa có `MoneyAccount ACTIVE` thực tế).
   - Bước 2 (*Đơn vị kinh doanh*): tên hiển thị, tên pháp lý, người đại diện, địa chỉ, số điện thoại liên hệ **không bắt buộc** (`ONB-R01`), ngành nghề kinh doanh (`businessActivities`).
   - Bước 3 (*Kiểm tra & Hoàn tất*): rà soát 3 thẻ tóm tắt; mục **Tùy chỉnh cửa hàng đầu tiên** thu gọn mặc định. Gửi `POST /api/v1/merchants/setup-wizard/group` với `Idempotency-Key` (UUID bản nháp): giữ nguyên khóa khi retry cùng payload (`201`), trả `409 GROUP_SETUP_IDEMPOTENCY_CONFLICT` khi payload thay đổi cùng khóa.
2. **Tự động khởi tạo Cửa hàng đầu tiên tại Backend (`GroupSetupWizardRequest`):**
   - `organization.store` và `organization.storeBusinessActivities` cho phép `null`/tùy chọn. Khi bỏ trống, `MerchantOperatorRegistrationService` & `StoreWriteApiImpl` tự động tạo `Store` đầu tiên `ACTIVE` kế thừa `displayName`, `legalAddress`, `timeZoneId`, `businessActivities`, số điện thoại hợp lệ (nếu có), loại mặc định `PHYSICAL_STORE` và sinh mã `ST-[A-Z2-9]{8}` không trùng lặp.
3. **Capability Readiness & WorkingContext Transition:**
   - `SALES` đạt `readiness=true, effective=true` khi Merchant trực thuộc có tối thiểu một `Store ACTIVE` (không còn trả `false` sau Setup); `FINANCE` giữ `readiness=false` kèm `readinessReason`/`remediationAction` cho tới khi có `MoneyAccount ACTIVE` thật.
   - Yêu cầu `GET /api/v1/groups/{groupId}/capability-selection` thuộc phạm vi Group, **không** đính kèm `X-Merchant-Id`.
   - Khi chuyển từ Group -> Merchant (`X-Merchant-Id`) và Merchant <-> Store (`X-Store-Id`), `AuthorizationFacade` xóa snapshot cũ theo ngữ cảnh mới và làm mới `/api/v1/authorization/views` từ Backend (không dùng lại `/api/v1/authorization/context`), mở khóa các phân hệ kinh doanh theo quyền thật của `GROUP_OWNER` (`GROUP`: 2, `MERCHANT`: 93, `STORE`: 9) mà **không** cấp `machine.*` hay `SYSTEM_*`.
