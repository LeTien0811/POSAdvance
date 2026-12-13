# AUTH-04 — Cập nhật metadata Role

## Tiến độ triển khai — 11/12/2026

**🟡 PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

Có metadata update API hiện hữu; permission set đã phát hành không được sửa trực tiếp; review field/version và audit.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md) và các checkpoint Core trước đó; chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Cập nhật metadata Role trong Authorization.

## 2. Ví dụ thực tế

Body permissionIds bị từ chối.

## 3. Luồng hoạt động

1. Kiểm tra owner-level permission và phạm vi
2. lock/version
3. chỉ update metadata nếu policy cho phép
4. audit

## 4. Business Rules

Không đổi roleScope, permissions, ownership qua API này; Initial Role bất biến với business actor; metadata update là đề xuất chưa chốt.

## 5. Entity và phụ thuộc

Role, Authorization, Audit. Chỉ module sở hữu được ghi dữ liệu.

## 6. API

PATCH /roles/{id}/info. Route minh họa dưới /api/v1; internal không public.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | RoleInfoRequest: roleName?,description?,version |
| Output | RoleDto: roleId,roleName,description,version |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Authorization service điều phối Cập nhật metadata Role; repository đọc/khóa theo ID, owner, scope, status và version; gọi API module phụ thuộc ở mục 5. Mutation/audit/history theo transaction; query filter trước count/pagination; retry idempotent.

## 9. Ngoại lệ và kiểm thử

| Error code | HTTP |
| --- | --- |
| ROLE_IMMUTABLE | 409 |
| PERMISSION_DENIED | 403 |
| CONCURRENT_MODIFICATION | 409 |

Test: Body permissionIds bị từ chối. Bổ sung kiểm tra actor ngoài nhánh, dependency failure, cạnh tranh và rollback khi có mutation.