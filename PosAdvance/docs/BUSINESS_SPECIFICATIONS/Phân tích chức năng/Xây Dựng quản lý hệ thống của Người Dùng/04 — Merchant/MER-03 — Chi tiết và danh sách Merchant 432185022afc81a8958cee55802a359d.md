# MER-03 — Chi tiết và danh sách Merchant

## Tiến độ triển khai — 11/12/2026

**🟡 PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

Có query Merchant và danh sách Merchant hiệu lực trực thuộc Group; review scope, paging, caller.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** thiết kế nghiệp vụ; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Chi tiết và danh sách Merchant trong Merchant.

## 2. Ví dụ thực tế

Group A thấy merchant trực thuộc, B không thấy A.

## 3. Luồng hoạt động

1. Resolve branch
2. filter trước pagination
3. trả summary/detail

## 4. Business Rules

Không truy vấn toàn Group chỉ vì role chung; internal caller contract. Actor, permission, scope và nhánh thực tế phải hợp lệ; không tin scope client.

## 5. Entity và phụ thuộc

Merchant, GroupMerchantAssignment, Authorization. Module sở hữu thực hiện ghi, module khác gọi qua API.

## 6. API

GET /merchants; /merchants/{id}; internal getMerchantById/getMerchantByIds. Route minh họa dưới /api/v1, internal không public. Mutation xác thực, kiểm tra quyền và version.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Request | MerchantFilter: groupId?,status?,page,size |
| Response | MerchantPage: items[merchantId,name,status,timezone],total,page,size |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Merchant service điều phối Chi tiết và danh sách Merchant; repository truy vấn theo ID, status, scope và version; gọi dependencies tại mục 5. Mutation dùng transaction, audit/outbox nếu cần; lock theo thứ tự ổn định, retry idempotent; query filter trước pagination.

## 9. Ngoại lệ và kiểm thử

| Code | HTTP |
| --- | --- |
| OUT_OF_BRANCH | 403 |
| MERCHANT_NOT_FOUND | 404 |

Test: Group A thấy merchant trực thuộc, B không thấy A. Kiểm tra thêm rollback khi dependency lỗi, actor ngoài nhánh, cạnh tranh và retry với mutation.