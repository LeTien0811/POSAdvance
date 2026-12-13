# MEM-03 — Cập nhật hồ sơ Member

## Tiến độ triển khai — 11/12/2026

**🟡 PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

Có luồng profile hiện hữu; chưa có chứng cứ chi tiết cập nhật source mới.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; API, DTO, tên lớp và error code đề xuất, chưa kiểm tra source.

## 1. Mục đích nghiệp vụ

Cập nhật hồ sơ Member. Phạm vi: Membership.

## 2. Ví dụ thực tế

Cập nhật phone hợp lệ; body chứa roleId bị từ chối.

## 3. Luồng hoạt động

1. Xác minh self
2. validate trường
3. lock/version
4. lưu profile và audit.

## 4. Business Rules

Không sửa uuid, status, roleId, email verified qua DTO này. Điện thoại tùy chọn, có thể bổ sung sau. Cập nhật liên hệ thông thường không yêu cầu Member INACTIVE; thay đổi Role/Permission/phạm vi phải theo UC quản trị tương ứng. Kiểm tra actor, Permission và nhánh thực tế đối với thao tác quản trị; không tin scope từ client.

## 5. Entity

Member; Keycloak. Chỉ module sở hữu được ghi Entity.

## 6. API

PATCH /api/v1/memberships/me/profile. Internal không expose REST. Xác thực và kiểm tra quyền trước mutation.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | UpdateMemberRequest: fullName:String?, phone:String?, version:Long |
| Output | MemberDetail: memberId, fullName, email, phone, status, version |
| Error | ErrorResponse(code,message,traceId,details?) |

## 8. Service và Repository

Membership service điều phối Cập nhật hồ sơ Member; repository đọc/khóa Context, Member hoặc History tùy luồng; gọi các API phụ thuộc nêu mục 5. Mutation và snapshot cùng transaction; optimistic version/identity fence cho thao tác cạnh tranh.

## 9. Ngoại lệ và kiểm thử

| HTTP / code | Kỳ vọng |
| --- | --- |
| 400 VALIDATION_ERROR | Từ chối an toàn, không ghi dở dang |
| 409 CONCURRENT_MODIFICATION | Từ chối an toàn, không ghi dở dang |
| 404 MEMBER_NOT_FOUND | Từ chối an toàn, không ghi dở dang |

Test chính: Cập nhật phone hợp lệ; body chứa roleId bị từ chối. Test bổ sung: actor ngoài nhánh, role không hợp lệ, hai request cạnh tranh và retry (nếu mutation).