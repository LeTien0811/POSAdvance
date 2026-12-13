# AUTH-09 — RolePermissionAssignment — liên kết bất biến

## Tiến độ triển khai — 11/12/2026

**🟡 PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

Có immutable permission set/copy-on-write theo báo cáo Core; cần review constraint, mọi writer và API cũ không sửa trực tiếp liên kết RolePermissionAssignment.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md) và các checkpoint Core trước đó; chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

RolePermissionAssignment — liên kết bất biến trong Authorization.

## 2. Ví dụ thực tế

Duplicate links bị chặn; edit link role cũ bị từ chối.

## 3. Luồng hoạt động

1. Chỉ gọi từ tạo/copy role mới
2. validate permission active và scope
3. insert unique roleId+permissionId
4. commit cùng Role; query links theo role

## 4. Business Rules

Không expose CRUD sửa links của Role đã phát hành; quyền thực tế tính cả status Permission; không xóa lịch sử.

## 5. Entity và phụ thuộc

RolePermissionAssignment, Role, Permission. Chỉ module sở hữu được ghi dữ liệu.

## 6. API

internal createRolePermissionAssignments/getPermissionsByRoleId. Route minh họa dưới /api/v1; internal không public.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | RolePermissionCommand: newRoleId,permissionIds:String[],operationId |
| Output | RolePermissionDto[]: assignmentId,roleId,permissionId,status |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Authorization service điều phối RolePermissionAssignment — liên kết bất biến; repository đọc/khóa theo ID, owner, scope, status và version; gọi API module phụ thuộc ở mục 5. Mutation/audit/history theo transaction; query filter trước count/pagination; retry idempotent.

## 9. Ngoại lệ và kiểm thử

| Error code | HTTP |
| --- | --- |
| ROLE_IMMUTABLE | 409 |
| PERMISSION_ESCALATION | 403 |
| VALIDATION_ERROR | 400 |

Test: Duplicate links bị chặn; edit link role cũ bị từ chối. Bổ sung kiểm tra actor ngoài nhánh, dependency failure, cạnh tranh và rollback khi có mutation.