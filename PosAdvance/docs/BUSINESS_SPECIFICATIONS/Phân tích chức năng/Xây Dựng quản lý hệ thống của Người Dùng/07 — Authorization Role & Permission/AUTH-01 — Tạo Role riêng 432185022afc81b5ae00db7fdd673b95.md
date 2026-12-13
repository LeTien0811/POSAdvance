# AUTH-01 — Tạo Role riêng

## Tiến độ triển khai — 11/12/2026

**🟡 PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

Có API tạo Role riêng; delegation theo scope/policy không cần sở hữu Permission, nhưng phải ngăn nâng quyền gián tiếp. Review RbacPolicy/seed và owner pool.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md) và các checkpoint Core trước đó; chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Tạo Role riêng trong Authorization.

## 2. Ví dụ thực tế

Store A1 tạo role STORE thuộc Group A; không tạo role GROUP; lỗi link rollback.

## 3. Luồng hoạt động

1. Xác minh actor ACTIVE và quyền tạo Role
2. lấy scope của actor từ context
3. resolve Group owner pool từ nhánh đã xác minh
4. kiểm tra từng Permission thuộc scope và quyền được cấp
5. tạo Role và links cùng transaction
6. audit

## 4. Business Rules

Không lấy owner/scope tùy ý từ body; không tạo initialRole từ business API; quyền cấp permission phải có policy chống escalation.

## 5. Entity và phụ thuộc

Role, RolePermissionAssignment, Permission; Membership, Organization. Chỉ module sở hữu được ghi dữ liệu.

## 6. API

POST /roles. Route minh họa dưới /api/v1; internal không public.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | Contract UI: roleCode,roleName,description tùy chọn và các lựa chọn quyền từ directory hợp lệ; backend ánh xạ sang Permission nội bộ. Cơ chế tham chiếu không lộ code/id cần khảo sát. |
| Output | RoleDto nghiệp vụ: thông tin Role và tên/mô tả quyền được phép quản lý; không trả code/id Permission nội bộ. Contract nội bộ giữ theo nhu cầu. |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Authorization service điều phối Tạo Role riêng; repository đọc/khóa theo ID, owner, scope, status và version; gọi API module phụ thuộc ở mục 5. Mutation/audit/history theo transaction; query filter trước count/pagination; retry idempotent.

## 9. Ngoại lệ và kiểm thử

| Error code | HTTP |
| --- | --- |
| PERMISSION_ESCALATION | 403 |
| OUT_OF_BRANCH | 403 |
| ROLE_CODE_CONFLICT | 409 |
| VALIDATION_ERROR | 400 |

Test: Store A1 tạo role STORE thuộc Group A; không tạo role GROUP; lỗi link rollback. Bổ sung kiểm tra actor ngoài nhánh, dependency failure, cạnh tranh và rollback khi có mutation.