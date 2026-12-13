# MER-04 — Thay đổi trạng thái Merchant

## Tiến độ triển khai — 11/12/2026

**🟠 CHANGE_REQUIRED · VERIFY: NOT_RUN**

Có status Merchant hiện hữu; DEC-02 mới yêu cầu toàn bộ nhánh ngừng hoạt động khi Group INACTIVE; cần đảm bảo không thể tự mở lại quyền dưới Group bị đình chỉ, và không xóa lý do khóa độc lập.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** thiết kế nghiệp vụ; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Thay đổi trạng thái Merchant trong Merchant.

## 2. Ví dụ thực tế

Inactive merchant không cấp quyền nghiệp vụ.

## 3. Luồng hoạt động

1. Kiểm tra quyền cấp sở hữu
2. lock
3. thống kê phụ thuộc
4. áp dụng policy trạng thái và deny quyền khi inactive
5. audit

## 4. Business Rules

Không xóa dữ liệu; cascade/khôi phục cần review, fail closed nếu chưa có policy. Actor, permission, scope và nhánh thực tế phải hợp lệ; không tin scope client.

## 5. Entity và phụ thuộc

Merchant, StoreAssignment, Context, Authorization. Module sở hữu thực hiện ghi, module khác gọi qua API.

## 6. API

PATCH /merchants/{id}/status. Route minh họa dưới /api/v1, internal không public. Mutation xác thực, kiểm tra quyền và version.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Request | MerchantStatusRequest: status,reason,version |
| Response | MerchantDto: merchantId,status,version |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Merchant service điều phối Thay đổi trạng thái Merchant; repository truy vấn theo ID, status, scope và version; gọi dependencies tại mục 5. Mutation dùng transaction, audit/outbox nếu cần; lock theo thứ tự ổn định, retry idempotent; query filter trước pagination.

## 9. Ngoại lệ và kiểm thử

| Code | HTTP |
| --- | --- |
| MERCHANT_NOT_FOUND | 404 |
| OUT_OF_BRANCH | 403 |
| DEPENDENCY_CONFLICT | 409 |

Test: Inactive merchant không cấp quyền nghiệp vụ. Kiểm tra thêm rollback khi dependency lỗi, actor ngoài nhánh, cạnh tranh và retry với mutation.