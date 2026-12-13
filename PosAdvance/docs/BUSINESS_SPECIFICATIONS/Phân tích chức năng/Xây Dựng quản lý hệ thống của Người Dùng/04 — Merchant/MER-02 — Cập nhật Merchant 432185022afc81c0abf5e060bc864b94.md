# MER-02 — Cập nhật Merchant

## Tiến độ triển khai — 11/12/2026

**🟡 PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

Có update Merchant hiện hữu theo báo cáo 03/04; chưa có bằng chứng chi tiết cho mọi field/validation.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** thiết kế nghiệp vụ; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Cập nhật Merchant trong Merchant.

## 2. Ví dụ thực tế

Merchant B không sửa A.

## 3. Luồng hoạt động

1. Resolve actor
2. kiểm tra nhánh/permission
3. validate
4. lock/version
5. update
6. audit

## 4. Business Rules

Không đổi ownership/assignment hoặc tập Capability Group qua profile; Merchant chỉ quản lý dữ liệu, Activity và thiết lập kinh doanh trong scope. Timezone kỳ cũ giữ snapshot theo policy. Actor, permission, scope và nhánh thực tế phải hợp lệ; không tin scope client.

## 5. Entity và phụ thuộc

Merchant, Authorization. Module sở hữu thực hiện ghi, module khác gọi qua API.

## 6. API

PATCH /merchants/{id}. Route minh họa dưới /api/v1, internal không public. Mutation xác thực, kiểm tra quyền và version.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Request | MerchantUpdateRequest: name?,timezone?,version |
| Response | MerchantDto: merchantId,name,timezone,status,version |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Merchant service điều phối Cập nhật Merchant; repository truy vấn theo ID, status, scope và version; gọi dependencies tại mục 5. Mutation dùng transaction, audit/outbox nếu cần; lock theo thứ tự ổn định, retry idempotent; query filter trước pagination.

## 9. Ngoại lệ và kiểm thử

| Code | HTTP |
| --- | --- |
| OUT_OF_BRANCH | 403 |
| MERCHANT_NOT_FOUND | 404 |
| CONCURRENT_MODIFICATION | 409 |

Test: Merchant B không sửa A. Kiểm tra thêm rollback khi dependency lỗi, actor ngoài nhánh, cạnh tranh và retry với mutation.