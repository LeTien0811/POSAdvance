# PKG-02-03-04 — Core Business & Authorization Foundation

- Task ID: `20-41-05_CODEX_PKG020304_CORE`; Agent: Codex.
- Repository: `/home/vance/Documents/PosAdvanceSource/fix/PosAdvance`; branch `main`; baseline `c5dc669abaccaf885f165c76f18215bdbcaded45`.
- Start: 2026-12-10 20:41:05; End: 2026-12-10 20:48:37 +0700; timezone Asia/Ho_Chi_Minh.
- Previous task: `20-10-11_CODEX_PKG01_COMMON_SECURITY`.
- Overall: **PARTIAL / BLOCKED**. Source edits need Owner review; no build, test, runtime or DB execution.

## Executive summary

Đã nối kiểm tra live Keycloak cho identity dùng trong Invitation và getMe; getMe dùng email đã đối chiếu với Keycloak. Setup Wizard hiện gọi getMe thông qua `requireSetupEligible`, nên nguồn xác minh được tái sử dụng; còn phải kiểm tra thứ tự transaction và lỗi thực tế. Group thêm query theo lô. Thao tác gán/thu hồi Role thông thường yêu cầu Member INACTIVE trước mutation, trừ gọi lại cùng Role không đổi. Role đang phát hành không thể thay tập Permission tại chỗ; không còn gọi tự chuyển Member khi copy Role mẫu. Tạm từ chối tạo/copy Role và vô hiệu hóa Role khi chưa đủ hợp đồng delegation / xử lý dependency an toàn.

Đây **không phải** triển khai đầy đủ 02-03-04. Group write, current MemberWorkingContext/History, role pool/owner mới, organization branch, permission enforcement và Setup Wizard/Group upgrade theo mô hình mới chưa hoàn thành. Source cũ vẫn là mô hình đang được các caller sử dụng và không được xem là an toàn hay tương thích thiết kế mới chỉ vì vẫn chạy được.

## Trước và sau

Trước: Membership chia thành Merchant/Store/Group assignment, Member–Role, WorkTerm; `BusinessRoles` dựa vào `MerchantRolesAssignment`; Group chỉ có read; getMe và invitation dùng JWT claim để xác nhận email. Sau: mô hình cũ vẫn tồn tại; có kiểm tra live và một số guard giảm nguy cơ sai thiết kế, không có chuyển đổi schema hoặc dữ liệu. `GroupQueryApi.findByIds` là query nội bộ, không chứng minh caller có quyền.

## Kết quả theo module

- IAM/Membership: `InvitationIdentityProviderImpl.currentVerified` đọc live account, kiểm subject, enabled, email verified, email trùng JWT; getMe gọi provider. 404 -> 401; lỗi provider -> 503. Khi email claim chưa verified vẫn phải refresh/đăng nhập lại theo contract cũ. Không đánh dấu full onboarding hay invitation hoàn thiện.
- Membership / Role: `MemberRoleWriteApiImpl` từ chối gán/thay/thu hồi qua luồng quản lý khi Member chưa INACTIVE; luồng gán ban đầu chuyên biệt cần review riêng.
- Authorization: `BusinessRoleManagementService` từ chối đổi permission trực tiếp; bỏ `moveTemplateMembers`; tạo/copy trả 503 `ROLE_DELEGATION_POLICY_UNAVAILABLE`; ngừng Role trả 409 `ROLE_RETIREMENT_DEPENDENCIES_UNAVAILABLE`. Khả năng này bị chặn thực sự và cần làm tiếp; metadata update với tập quyền không đổi vẫn theo kiểm tra cũ.
- Group: `findByIds` gom truy vấn một lần, trả các Group tồn tại; caller tự xác minh nhánh và quyền. Chưa có write/status/upgrade.
- Merchant/Store: chưa sửa; còn phải rà binding, uniqueness đồng thời, ownership, review API/DTO và hoạt động theo nhánh mới.
- Common/Context/RequirePermission: giữ chỉnh sửa PKG-01, chưa chuyển sang nguồn MemberWorkingContext mới. JWT claim trong request thông thường không tương đương kiểm tra live Keycloak cho mọi request.

## Blockers và công việc tiếp

1. Chính sách delegation mới yêu cầu không nâng quyền, nhưng tài liệu ghi mapping/permission cấp chưa chốt; quyết định cũ cho phép cấp Permission không sở hữu cùng scope. Không thể an toàn suy ra quy tắc. Tạo/copy Role đang bị khóa.
2. Chưa có authoritative `MemberWorkingContext` / `MemberWorkingHistory`, organization branch, owner pool và migration đã đối soát dữ liệu. Không tạo bảng song song và không gắn quyền giả.
3. Role retirement chưa xác minh Invitation/Renewal, di chuyển Role, khóa và rollback. Group upgrade thiếu Group Owner Role, chuyển quyền sở hữu và history trong một transaction.
4. Source có khả năng cấp quyền theo assignment cũ; còn trường hợp WorkTerm thiếu thì `MemberContextApiImpl.requireCurrentTerm` trả về bình thường. Đặc biệt không dùng như bằng chứng đã ngăn mọi user hết hạn khi chưa kiểm tra dữ liệu/migration.
5. Các vấn đề PKG-01: cookie bearer + CSRF disabled, trusted proxy, audience/issuer configuration, Redis fail-closed và Flyway auto-repair cần review theo môi trường. `application.yaml` khai báo ddl-auto update; không thay cấu hình hoặc kết nối DB.

## Kiểm tra và bàn giao

Đã tìm kiếm source/uses và đọc tài liệu module cùng các use case trên Notion, song chưa thể khẳng định đã review sâu toàn bộ 315 file và mọi caller. Xem `evidence/` để truy vết; phân loại KEEP/VERIFY không là chứng nhận. Không sửa migration, không chạy SQL. Build/Test/Runtime/Keycloak: **NOT RUN**. Không tạo test source. Các mốc kiểm thử đề xuất trong `07_TEST_PLAN.md`.

**Next readiness:** chưa đủ điều kiện tích hợp Invitation + Renewal/Scheduler theo thiết kế mới; có thể tiếp tục source và review contract. Không deploy hoặc test dữ liệu thật dựa vào báo cáo này. Tracker Notion được thêm mục PKG-02-03-04, giữ lịch sử cũ, chưa đánh dấu REVIEWED/PASS.
