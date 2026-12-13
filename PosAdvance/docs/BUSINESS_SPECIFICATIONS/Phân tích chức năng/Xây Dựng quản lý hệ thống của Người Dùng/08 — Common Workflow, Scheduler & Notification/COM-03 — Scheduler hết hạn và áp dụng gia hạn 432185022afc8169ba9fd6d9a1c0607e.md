# COM-03 — Scheduler hết hạn và áp dụng gia hạn

## Tiến độ triển khai — 11/12/2026

**🟠 CHANGE_REQUIRED · VERIFY: NOT_RUN**

Có scheduler renewal trước activation/expiration, từng record và Group branch; DEC-04 yêu cầu chống race CANCEL/APPLY; DEC-02 cần ngăn cấp quyền khi nhánh đình chỉ.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Scheduler hết hạn và áp dụng gia hạn trong Common.

## 2. Ví dụ thực tế

Hai scheduler không tạo hai kỳ mới; lỗi đơn không cấp quyền quá hạn.

## 3. Luồng hoạt động

1. Chạy 00:00 local
2. tìm WORKING/PENDING đã đến end
3. khóa identity
4. tìm approved renewal hợp lệ
5. gọi expire/applyRenewal
6. ghi kết quả

## 4. Business Rules

Giữ kỳ cũ INACTIVE; kỳ mới riêng; không cấp quyền hồi tố; khóa role change khi role khác; retry idempotent.

## 5. Entity và phụ thuộc

Membership, Renewal, Authorization fence. Chỉ module sở hữu được ghi dữ liệu.

## 6. API

internal WorkingExpirationScheduler. Route minh họa dưới /api/v1; internal không public.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | JobCommand: asOf,timezone,batchSize,cursor? |
| Output | JobResult: expired,renewed,failed,nextCursor? |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Common service điều phối Scheduler hết hạn và áp dụng gia hạn; repository đọc/khóa theo ID, owner, scope, status và version; gọi API module phụ thuộc ở mục 5. Mutation/audit/history theo transaction; query filter trước count/pagination; retry idempotent.

## 9. Ngoại lệ và kiểm thử

| Error code | HTTP |
| --- | --- |
| WORKING_CONFLICT | 409 |
| ROLE_INVALID | 409 |
| DEPENDENCY_UNAVAILABLE | 503 |

Test: Hai scheduler không tạo hai kỳ mới; lỗi đơn không cấp quyền quá hạn. Bổ sung kiểm tra actor ngoài nhánh, dependency failure, cạnh tranh và rollback khi có mutation.