# REN-03 — Member ký hoặc từ chối

## Tiến độ triển khai — 11/12/2026

**🟢 SOURCE_REPORTED · VERIFY: NOT_RUN**

Có ký/từ chối theo revision và hash; review identity, replay và chữ ký cũ.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** thiết kế nghiệp vụ; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Member ký hoặc từ chối trong Working Renewal.

## 2. Ví dụ thực tế

Hash cũ bị chặn; Member A không ký đơn B.

## 3. Luồng hoạt động

1. Xác minh đúng Member
2. lock/version
3. so hash nội dung
4. ghi xác nhận và chuyển PENDING_APPROVAL hoặc REJECTED
5. audit

## 4. Business Rules

Không ký thay; xác nhận gắn revision; chữ ký ứng dụng không mặc định chữ ký số pháp lý. Actor, permission, scope và nhánh thực tế phải hợp lệ; không tin scope client.

## 5. Entity và phụ thuộc

Renewal, Member, Keycloak, Workflow. Module sở hữu thực hiện ghi, module khác gọi qua API.

## 6. API

POST /renewals/{id}/sign; /reject. Route minh họa dưới /api/v1, internal không public. Mutation xác thực, kiểm tra quyền và version.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Request | SignRenewalRequest: version,contentHash,confirmed:Boolean; RejectRequest: reason,version |
| Response | RenewalDto: renewalId,status,signedBy,signedAt,version |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Working Renewal service điều phối Member ký hoặc từ chối; repository truy vấn theo ID, status, scope và version; gọi dependencies tại mục 5. Mutation dùng transaction, audit/outbox nếu cần; lock theo thứ tự ổn định, retry idempotent; query filter trước pagination.

## 9. Ngoại lệ và kiểm thử

| Code | HTTP |
| --- | --- |
| SIGNATURE_INVALID | 409 |
| RENEWAL_STATE_INVALID | 409 |
| PERMISSION_DENIED | 403 |

Test: Hash cũ bị chặn; Member A không ký đơn B. Kiểm tra thêm rollback khi dependency lỗi, actor ngoài nhánh, cạnh tranh và retry với mutation.