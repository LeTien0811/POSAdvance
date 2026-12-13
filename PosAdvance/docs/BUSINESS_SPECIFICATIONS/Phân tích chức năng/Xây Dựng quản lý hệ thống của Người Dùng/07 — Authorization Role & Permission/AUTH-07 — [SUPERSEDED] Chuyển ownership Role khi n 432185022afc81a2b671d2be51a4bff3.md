# AUTH-07 — [SUPERSEDED] Chuyển ownership Role khi nâng cấp Group (lịch sử)

## Quyết định hiện hành / delta — 12/12/2026

SUPERSEDED đối với onboarding mới: không cần chuyển ownership Role do upgrade; role pool cấp Group từ đầu. Giữ invariant ID, scope, quyền, lịch sử và không nâng quyền gián tiếp. Khảo sát đường legacy trước quyết định kỹ thuật.

ARCHIVE / SUPERSEDED — toàn bộ luồng, API, DTO và test bên dưới chỉ mô tả thiết kế cũ, không thuộc nghiệp vụ mới. Không triển khai lại từ trang này. Khảo sát caller và dữ liệu dev/test trước quyết định xử lý source legacy; không tự xóa code/migration.

## Tiến độ triển khai — 11/12/2026

**🟢 SOURCE_REPORTED · VERIFY: NOT_RUN**

Có chuyển ownership Custom Role khi Group upgrade; giữ ID/provenance/permission; review collision và DEC-05 upgrade khi thêm Merchant thứ hai.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md) và các checkpoint Core trước đó; chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Chuyển ownership Role khi nâng cấp Group trong Authorization.

## 2. Ví dụ thực tế

Upgrade lỗi rollback ownership; nhân viên giữ roleId.

## 3. Luồng hoạt động

1. Xác minh workflow upgrade và link tổ chức
2. khóa các role custom owner Merchant
3. kiểm tra xung đột mã role
4. đổi ownerScope/ownerId
5. giữ ID, scope, permissions, provenance
6. audit cùng transaction upgrade

## 4. Business Rules

Không chuyển initial; không tự mở rộng data access; cách xử lý trùng roleCode cần review.

## 5. Entity và phụ thuộc

Role, Group, Merchant, Membership. Chỉ module sở hữu được ghi dữ liệu.

## 6. API

internal transferOwnership. Route minh họa dưới /api/v1; internal không public.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | TransferRoleOwnershipCommand: merchantId,groupId,operationId |
| Output | TransferRoleOwnershipResult: roleIds:String[],count:Int |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Authorization service điều phối Chuyển ownership Role khi nâng cấp Group; repository đọc/khóa theo ID, owner, scope, status và version; gọi API module phụ thuộc ở mục 5. Mutation/audit/history theo transaction; query filter trước count/pagination; retry idempotent.

## 9. Ngoại lệ và kiểm thử

| Error code | HTTP |
| --- | --- |
| GROUP_CONFLICT | 409 |
| ROLE_CODE_CONFLICT | 409 |
| CONCURRENT_MODIFICATION | 409 |

Test: Upgrade lỗi rollback ownership; nhân viên giữ roleId. Bổ sung kiểm tra actor ngoài nhánh, dependency failure, cạnh tranh và rollback khi có mutation.