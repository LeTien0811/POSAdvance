# AUTH-02 — Sao chép và tùy chỉnh Role

## Tiến độ triển khai — 11/12/2026

**🟡 PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

Có create/copy, immutable permission set; review quyền delegation và provenance.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md) và các checkpoint Core trước đó; chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Sao chép và tùy chỉnh Role trong Authorization.

## 2. Ví dụ thực tế

Copy initial và custom đều giữ nguyên bản gốc; Store B1 cùng Group có thể chọn role mới nếu hợp lệ.

## 3. Luồng hoạt động

1. Kiểm tra source được xem/sử dụng và actor có quyền tạo
2. đọc source permissions
3. áp dụng add/remove
4. validate toàn bộ quyền cấp
5. tạo Role mới theo scope actor, owner tổ chức
6. tạo links
7. audit

## 4. Business Rules

Role gốc không đổi; không tự đổi roleId nhân viên; custom role dùng chung trong pool tương thích scope; mapping source khác scope cần review.

## 5. Entity và phụ thuộc

Role, RolePermissionAssignment, Permission; Membership, Organization. Chỉ module sở hữu được ghi dữ liệu.

## 6. API

POST /roles/{id}/copy. Route minh họa dưới /api/v1; internal không public.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | Contract UI: thông tin Role mới, các lựa chọn quyền thêm/bớt từ directory hợp lệ, sourceVersion; backend ánh xạ và xác minh, không yêu cầu client biết code/id Permission nội bộ. |
| Output | RoleDto nghiệp vụ: thông tin Role mới, nguồn và tên/mô tả quyền theo phạm vi; không trả code/id Permission nội bộ. |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Authorization service điều phối Sao chép và tùy chỉnh Role; repository đọc/khóa theo ID, owner, scope, status và version; gọi API module phụ thuộc ở mục 5. Mutation/audit/history theo transaction; query filter trước count/pagination; retry idempotent.

## 9. Ngoại lệ và kiểm thử

| Error code | HTTP |
| --- | --- |
| ROLE_NOT_FOUND | 404 |
| PERMISSION_ESCALATION | 403 |
| ROLE_INVALID | 409 |
| CONCURRENT_MODIFICATION | 409 |

Test: Copy initial và custom đều giữ nguyên bản gốc; Store B1 cùng Group có thể chọn role mới nếu hợp lệ. Bổ sung kiểm tra actor ngoài nhánh, dependency failure, cạnh tranh và rollback khi có mutation.