# INV-02 — Gửi và gửi lại lời mời

## Tiến độ triển khai — 11/12/2026

**🟡 PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

Có send/resend cả ba scope, approval receipt, token generation và Idempotency-Key; review outbox, UI quản trị, retry.

DEC-05 chỉ loại bỏ lời mời/liên kết Merchant/Store từ tổ chức ngoài; Invitation nhân viên vẫn thuộc scope. DEC-02 yêu cầu chặn thao tác khi Group cha INACTIVE; review theo nhánh.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** thiết kế nghiệp vụ; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Gửi và gửi lại lời mời trong Invitation.

## 2. Ví dụ thực tế

Resend làm token cũ vô hiệu; retry không gửi trùng.

## 3. Luồng hoạt động

1. Khóa lời mời
2. kiểm tra quyền, nhánh, role, approval nếu policy yêu cầu
3. phát token ngẫu nhiên, lưu hash/expiry
4. vô hiệu token cũ khi resend
5. enqueue email
6. audit

## 4. Business Rules

Không gửi lời mời đã accepted/cancelled; không ghi raw token vào log; delivery status tách business status; count theo xác nhận gửi đề xuất. Actor, permission, scope và nhánh thực tế phải hợp lệ; không tin scope client.

## 5. Entity và phụ thuộc

Invitation, Role, Workflow, Notification/Outbox. Module sở hữu thực hiện ghi, module khác gọi qua API.

## 6. API

POST /invitations/{id}/send; /resend. Route minh họa dưới /api/v1, internal không public. Mutation xác thực, kiểm tra quyền và version.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Request | SendInvitationRequest: version, idempotencyKey |
| Response | InvitationSendResponse: invitationId,status,deliveryStatus,sendCount |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Invitation service điều phối Gửi và gửi lại lời mời; repository truy vấn theo ID, status, scope và version; gọi dependencies tại mục 5. Mutation dùng transaction, audit/outbox nếu cần; lock theo thứ tự ổn định, retry idempotent; query filter trước pagination.

## 9. Ngoại lệ và kiểm thử

| Code | HTTP |
| --- | --- |
| INVITATION_STATE_INVALID | 409 |
| ROLE_INVALID | 409 |
| APPROVAL_REQUIRED | 409 |
| CONCURRENT_MODIFICATION | 409 |

Test: Resend làm token cũ vô hiệu; retry không gửi trùng. Kiểm tra thêm rollback khi dependency lỗi, actor ngoài nhánh, cạnh tranh và retry với mutation.