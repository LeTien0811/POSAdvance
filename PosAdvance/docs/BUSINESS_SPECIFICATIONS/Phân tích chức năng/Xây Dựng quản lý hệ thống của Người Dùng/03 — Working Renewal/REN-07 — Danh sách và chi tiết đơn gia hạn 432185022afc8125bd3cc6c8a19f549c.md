# REN-07 — Danh sách và chi tiết đơn gia hạn

## Tiến độ triển khai — 11/12/2026

**🟠 CHANGE_REQUIRED · VERIFY: NOT_RUN**

Có danh sách cá nhân/quản lý, queue lọc WORKING_RENEWAL; review pagination, approver scope và ngoại lệ cấp cao nhất DEC-03.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** thiết kế nghiệp vụ; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Danh sách và chi tiết đơn gia hạn trong Working Renewal.

## 2. Ví dụ thực tế

Count đúng nhánh; self xem đơn cũ.

## 3. Luồng hoạt động

1. Resolve self/manager
2. lọc nhánh trước pagination
3. trả projection; internal scheduler tìm APPROVED theo kỳ

## 4. Business Rules

Self xem đơn mình; manager không xem nhánh khác; không lộ chữ ký ngoài quyền. Actor, permission, scope và nhánh thực tế phải hợp lệ; không tin scope client.

## 5. Entity và phụ thuộc

Renewal, Authorization, Organization. Module sở hữu thực hiện ghi, module khác gọi qua API.

## 6. API

GET /renewals; /renewals/{id}; internal getById/getByIds/getByMemberId/getByWorkingId/getByWorkingSpaceId/getApprovedRenewalByWorkingId. Route minh họa dưới /api/v1, internal không public. Mutation xác thực, kiểm tra quyền và version.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Request | RenewalFilter: memberId?,workingId?,scope?,workingSpaceId?,status?,page,size |
| Response | RenewalPage: items[renewalId,memberId,status,term,roleId],total,page,size |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Working Renewal service điều phối Danh sách và chi tiết đơn gia hạn; repository truy vấn theo ID, status, scope và version; gọi dependencies tại mục 5. Mutation dùng transaction, audit/outbox nếu cần; lock theo thứ tự ổn định, retry idempotent; query filter trước pagination.

## 9. Ngoại lệ và kiểm thử

| Code | HTTP |
| --- | --- |
| OUT_OF_BRANCH | 403 |
| RENEWAL_NOT_FOUND | 404 |
| VALIDATION_ERROR | 400 |

Test: Count đúng nhánh; self xem đơn cũ. Kiểm tra thêm rollback khi dependency lỗi, actor ngoài nhánh, cạnh tranh và retry với mutation.