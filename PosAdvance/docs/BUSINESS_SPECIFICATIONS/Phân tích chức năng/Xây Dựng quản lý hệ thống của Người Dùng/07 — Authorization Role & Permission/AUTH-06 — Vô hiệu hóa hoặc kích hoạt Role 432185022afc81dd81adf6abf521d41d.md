# AUTH-06 — Vô hiệu hóa hoặc kích hoạt Role

## Tiến độ triển khai — 11/12/2026

**🟡 PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

Có transaction replacement/retire, batch khóa theo nhánh/member, fence Group; vẫn cần lifecycle hợp lệ cho invitation và renewal đã ký, không sửa âm thầm; review idempotency và không tự mở khóa hạn chế độc lập.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md) và các checkpoint Core trước đó; chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Vô hiệu hóa hoặc kích hoạt Role trong Authorization.

## 2. Ví dụ thực tế

Race accept vs disable phải serialize; còn pending context hoặc đơn gia hạn phụ thuộc thì block.

## 3. Luồng hoạt động

1. Actor có quyền cấp sở hữu
2. xác minh replacement và xử lý khóa/đổi role theo MEM-05/11
3. khóa role và đồng bộ thao tác gán
4. kiểm tra không còn dependency hiệu lực
5. INACTIVE
6. audit; mở lại theo policy

## 4. Business Rules

Không vô hiệu role chung từ Store; không xóa; không tự mở khóa Member; không sửa đơn đã ký để đổi role; Initial Role chỉ SYSTEM quản trị theo policy. Thay đổi quản trị có kế hoạch ảnh hưởng quyền cần xử lý toàn bộ Member liên quan ở INACTIVE; giữ dependency checks và không trì hoãn thu hồi truy cập khẩn cấp theo thẩm quyền.

## 5. Entity và phụ thuộc

Role, Membership, Invitation, Renewal, Authorization fence. Chỉ module sở hữu được ghi dữ liệu.

## 6. API

PATCH /roles/{id}/status. Route minh họa dưới /api/v1; internal không public.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | RoleStatusRequest: status,reason,replacementRoleId?,version |
| Output | RoleDto: roleId,status,version |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Authorization service điều phối Vô hiệu hóa hoặc kích hoạt Role; repository đọc/khóa theo ID, owner, scope, status và version; gọi API module phụ thuộc ở mục 5. Mutation/audit/history theo transaction; query filter trước count/pagination; retry idempotent.

## 9. Ngoại lệ và kiểm thử

| Error code | HTTP |
| --- | --- |
| ROLE_IN_USE | 409 |
| PERMISSION_DENIED | 403 |
| ROLE_INVALID | 409 |
| CONCURRENT_MODIFICATION | 409 |

Test: Race accept vs disable phải serialize; còn pending context hoặc đơn gia hạn phụ thuộc thì block. Bổ sung kiểm tra actor ngoài nhánh, dependency failure, cạnh tranh và rollback khi có mutation.

## 10. Sequence diagram (Mermaid — thiết kế đề xuất)

```mermaid
sequenceDiagram
actor G as Owner-level manager
participant A as Authorization
participant M as Membership
participant B as Business writes
G->>A: Preview role usage and replacement
A->>M: Query affected contexts
A-->>G: Impact summary
G->>M: Bulk inactive
M->>B: Block new writes and drain authorized writes
M-->>G: Safe lock confirmed
G->>M: Bulk update role
M->>M: Validate replacement and append history
G->>A: Disable old role
A->>M: Recheck all effective dependencies
A-->>G: Inactive or conflict
G->>M: Bulk active eligible members
```