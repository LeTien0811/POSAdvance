# MER-05 — Liên kết Merchant–Store

## Tiến độ triển khai — 11/12/2026

**🟠 CHANGE_REQUIRED · VERIFY: NOT_RUN**

Có Store binding canonical và create Store; DEC-05 V1 chỉ tạo Store thuộc Merchant, không mời/liên kết Store ngoài. Rà các endpoint link/reparent cũ, không mở luồng ngoài scope; bảo toàn unique active và dữ liệu lịch sử.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** thiết kế nghiệp vụ; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Liên kết Merchant–Store trong Merchant.

## 2. Ví dụ thực tế

Hai merchant cạnh tranh link cùng Store chỉ một thành công.

## 3. Luồng hoạt động

1. Kiểm tra cả hai thực thể
2. khóa Store và Merchant
3. kiểm tra unique active
4. tạo liên kết hoặc đổi trạng thái theo policy
5. audit

## 4. Business Rules

Store mới được tạo và binding Merchant cùng transaction trong Setup Wizard hoặc luồng tạo Store; Merchant thuộc Group. Store tối đa một Merchant active; V1 không mời/link Store ngoài hoặc reparent tùy tiện; query đúng nhánh. Actor, permission, scope và nhánh thực tế phải hợp lệ; không tin scope client.

## 5. Entity và phụ thuộc

MerchantStoreAssignment, Merchant, Store, Authorization. Module sở hữu thực hiện ghi, module khác gọi qua API.

## 6. API

internal assignmentStore; PATCH /merchants/{id}/store-assignments/{assignmentId}/status; queries by Store/Merchant ID. Route minh họa dưới /api/v1, internal không public. Mutation xác thực, kiểm tra quyền và version.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Request | StoreAssignmentCommand: merchantId,storeId,status?,version? |
| Response | MerchantStoreAssignmentDto: assignmentId,merchantId,storeId,status |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Merchant service điều phối Liên kết Merchant–Store; repository truy vấn theo ID, status, scope và version; gọi dependencies tại mục 5. Mutation dùng transaction, audit/outbox nếu cần; lock theo thứ tự ổn định, retry idempotent; query filter trước pagination.

## 9. Ngoại lệ và kiểm thử

| Code | HTTP |
| --- | --- |
| ASSIGNMENT_CONFLICT | 409 |
| STORE_NOT_FOUND | 404 |
| OUT_OF_BRANCH | 403 |

Test: Hai merchant cạnh tranh link cùng Store chỉ một thành công. Kiểm tra thêm rollback khi dependency lỗi, actor ngoài nhánh, cạnh tranh và retry với mutation.