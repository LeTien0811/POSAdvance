# MEM-11 — Thay đổi Role cá nhân/hàng loạt

## Quyết định hiện hành / delta — 12/12/2026

Xác nhận giữ yêu cầu Member INACTIVE và drain trước đổi Role cá nhân/hàng loạt. Phạm vi thay đổi quyền/phạm vi phải xét mọi nhân viên chịu tác động; không tự mở khóa hạn chế độc lập. Không yêu cầu INACTIVE cho cập nhật liên hệ hoặc chỉ vì đổi Capability Group. Khóa khẩn cấp không bị trì hoãn.

Quy tắc hiện hành nằm trực tiếp trong các mục nghiệp vụ bên dưới. Trang 00 chỉ là bản lưu truy vết, không phải tài liệu bắt buộc đọc kèm. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN.

## Tiến độ triển khai — 11/12/2026

**🟡 PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

Đã nối role change canonical và batch replacement; review lock/revalidation, không tự mở khóa hạn chế khác.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; API, DTO, tên lớp và error code đề xuất, chưa kiểm tra source.

## 1. Mục đích nghiệp vụ

Thay đổi Role cá nhân/hàng loạt. Phạm vi: Membership.

## 2. Ví dụ thực tế

Một target ACTIVE rollback cả batch; ghi history lỗi rollback.

## 3. Luồng hoạt động

1. Xác minh toàn bộ target và replacement
2. xác nhận account INACTIVE và đã drain
3. lock
4. kiểm tra role active/scope/owner
5. update roleId
6. snapshot trước/sau
7. commit.

## 4. Business Rules

Không thực hiện thay đổi quản trị Role/Permission/phạm vi có kế hoạch khi Member chịu ảnh hưởng ACTIVE; Role chung phải xét toàn bộ người bị ảnh hưởng. Không đổi kỳ qua UC này; all-or-nothing; không tự kích hoạt. Không áp dụng yêu cầu INACTIVE cho liên hệ thông thường hoặc mặc nhiên khi đổi Capability Group; khóa khẩn cấp không trì hoãn. Kiểm tra actor, Permission và nhánh thực tế đối với thao tác quản trị; không tin scope từ client.

## 5. Entity

Member, Context, History; Authorization, Role, fence. Chỉ module sở hữu được ghi Entity.

## 6. API

POST /api/v1/memberships/working/roles. Internal không expose REST. Xác thực và kiểm tra quyền trước mutation.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | UpdateRolesRequest: items[{workingId,roleId,version}], operationId |
| Output | UpdateRolesResponse: changedWorkingIds[], operationId |
| Error | ErrorResponse(code,message,traceId,details?) |

## 8. Service và Repository

Membership service điều phối Thay đổi Role cá nhân/hàng loạt; repository đọc/khóa Context, Member hoặc History tùy luồng; gọi các API phụ thuộc nêu mục 5. Mutation và snapshot cùng transaction; optimistic version/identity fence cho thao tác cạnh tranh.

## 9. Ngoại lệ và kiểm thử

| HTTP / code | Kỳ vọng |
| --- | --- |
| 409 MEMBER_MUST_BE_INACTIVE | Từ chối an toàn, không ghi dở dang |
| 409 ROLE_INVALID | Từ chối an toàn, không ghi dở dang |
| 403 OUT_OF_BRANCH | Từ chối an toàn, không ghi dở dang |
| 409 CONCURRENT_MODIFICATION | Từ chối an toàn, không ghi dở dang |

Test chính: Một target ACTIVE rollback cả batch; ghi history lỗi rollback. Test bổ sung: actor ngoài nhánh, role không hợp lệ, hai request cạnh tranh và retry (nếu mutation).