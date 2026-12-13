# INV-07 — Xử lý lời mời hết hạn

## Tiến độ triển khai — 11/12/2026

**🟢 SOURCE_REPORTED · VERIFY: NOT_RUN**

Có scheduler expiration cả ba scope; review catch-up, concurrency và retry.

DEC-05 chỉ loại bỏ lời mời/liên kết Merchant/Store từ tổ chức ngoài; Invitation nhân viên vẫn thuộc scope. DEC-02 yêu cầu chặn thao tác khi Group cha INACTIVE; review theo nhánh.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** thiết kế nghiệp vụ; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Xử lý lời mời hết hạn trong Invitation.

## 2. Ví dụ thực tế

Job chậm vẫn từ chối token quá hạn.

## 3. Luồng hoạt động

1. Kiểm tra expiry tại inspect/accept
2. đánh dấu hiệu lực hết hạn hoặc job audit theo policy
3. không cho token dùng lại

## 4. Business Rules

Trạng thái EXPIRED riêng chưa chốt; expiresAt là nguồn kiểm tra; không tự accept. Actor, permission, scope và nhánh thực tế phải hợp lệ; không tin scope client.

## 5. Entity và phụ thuộc

Invitation, Notification. Module sở hữu thực hiện ghi, module khác gọi qua API.

## 6. API

internal expireInvitation/checkValidity. Route minh họa dưới /api/v1, internal không public. Mutation xác thực, kiểm tra quyền và version.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Request | InvitationValidityCommand: invitationId,asOf |
| Response | InvitationValidityResult: invitationId,valid,reason |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Invitation service điều phối Xử lý lời mời hết hạn; repository truy vấn theo ID, status, scope và version; gọi dependencies tại mục 5. Mutation dùng transaction, audit/outbox nếu cần; lock theo thứ tự ổn định, retry idempotent; query filter trước pagination.

## 9. Ngoại lệ và kiểm thử

| Code | HTTP |
| --- | --- |
| INVITATION_EXPIRED | 410 |
| INVITATION_STATE_INVALID | 409 |

Test: Job chậm vẫn từ chối token quá hạn. Kiểm tra thêm rollback khi dependency lỗi, actor ngoài nhánh, cạnh tranh và retry với mutation.