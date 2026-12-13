# AUTH-03 — Danh sách, chi tiết và Role có thể gán

## Tiến độ triển khai — 11/12/2026

**🟡 PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

Có Role Query và assignable pool; báo cáo 04 yêu cầu review cross-branch, ownership/pool, seed và pagination.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md) và các checkpoint Core trước đó; chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Danh sách, chi tiết và Role có thể gán trong Authorization.

## 2. Ví dụ thực tế

Hai Merchant cùng Group dùng chung role nhưng không gán cho nhân viên nhánh khác.

## 3. Luồng hoạt động

1. Resolve actor và target branch
2. tìm Initial Role phù hợp + custom role đúng owner pool
3. lọc roleScope, status và quyền xem/gán
4. paginate
5. trả projection

## 4. Business Rules

Danh sách quản lý có thể gồm inactive; assignable chỉ active; quyền xem không đồng nghĩa quyền gán. Role Pool cấp Group từ đầu, vẫn lọc đúng scope/nhánh. Chi tiết Role cho UI chỉ hiển thị tên/mô tả Permission được phép quản lý, không code/id nội bộ; mapping scope viewer/target cần review.

## 5. Entity và phụ thuộc

Role, Permission, Membership, Organization. Chỉ module sở hữu được ghi dữ liệu.

## 6. API

GET /roles; /roles/{id}; /roles/assignable; internal getRoleById/getRoleByIds. Route minh họa dưới /api/v1; internal không public.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | RoleFilter: targetScope?,targetWorkingSpaceId?,status?,keyword?,page,size |
| Output | RolePage: items[roleId,roleName,roleScope,ownerScope,ownerId,initialRole,status],total,page,size |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Authorization service điều phối Danh sách, chi tiết và Role có thể gán; repository đọc/khóa theo ID, owner, scope, status và version; gọi API module phụ thuộc ở mục 5. Mutation/audit/history theo transaction; query filter trước count/pagination; retry idempotent.

## 9. Ngoại lệ và kiểm thử

| Error code | HTTP |
| --- | --- |
| OUT_OF_BRANCH | 403 |
| ROLE_NOT_FOUND | 404 |
| PERMISSION_DENIED | 403 |

Test: Hai Merchant cùng Group dùng chung role nhưng không gán cho nhân viên nhánh khác. Bổ sung kiểm tra actor ngoài nhánh, dependency failure, cạnh tranh và rollback khi có mutation.