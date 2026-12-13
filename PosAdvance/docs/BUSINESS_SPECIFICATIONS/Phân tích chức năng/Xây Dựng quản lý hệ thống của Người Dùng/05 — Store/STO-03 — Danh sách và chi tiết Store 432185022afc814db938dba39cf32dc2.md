# STO-03 — Danh sách và chi tiết Store

## Tiến độ triển khai — 11/12/2026

**🟡 PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

Có query/status hiện có; review filtering trước pagination, branch/binding và hiển thị khi Group INACTIVE.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** thiết kế nghiệp vụ; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Danh sách và chi tiết Store trong Store.

## 2. Ví dụ thực tế

Store B1 không truy vấn A1.

## 3. Luồng hoạt động

1. Lọc Store theo actor và assignment active
2. pagination
3. trả projection

## 4. Business Rules

Không mở dữ liệu cross merchant; query nội bộ có caller contract. Actor, permission, scope và nhánh thực tế phải hợp lệ; không tin scope client.

## 5. Entity và phụ thuộc

Store, MerchantStoreAssignment, Authorization. Module sở hữu thực hiện ghi, module khác gọi qua API.

## 6. API

GET /stores; /stores/{id}; internal getStoreById/getStoreByIds. Route minh họa dưới /api/v1, internal không public. Mutation xác thực, kiểm tra quyền và version.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Request | StoreFilter: merchantId?,status?,page,size |
| Response | StorePage: items[storeId,name,merchantId,status],total,page,size |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Store service điều phối Danh sách và chi tiết Store; repository truy vấn theo ID, status, scope và version; gọi dependencies tại mục 5. Mutation dùng transaction, audit/outbox nếu cần; lock theo thứ tự ổn định, retry idempotent; query filter trước pagination.

## 9. Ngoại lệ và kiểm thử

| Code | HTTP |
| --- | --- |
| STORE_NOT_FOUND | 404 |
| OUT_OF_BRANCH | 403 |

Test: Store B1 không truy vấn A1. Kiểm tra thêm rollback khi dependency lỗi, actor ngoài nhánh, cạnh tranh và retry với mutation.