# INV-03 — Inspect lời mời

## Tiến độ triển khai — 11/12/2026

**🟢 SOURCE_REPORTED · VERIFY: NOT_RUN**

Có inspect Group/Merchant/Store; review token/email/expiry và caller UI.

DEC-05 chỉ loại bỏ lời mời/liên kết Merchant/Store từ tổ chức ngoài; Invitation nhân viên vẫn thuộc scope. DEC-02 yêu cầu chặn thao tác khi Group cha INACTIVE; review theo nhánh.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** thiết kế nghiệp vụ; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Inspect lời mời trong Invitation.

## 2. Ví dụ thực tế

Email khác bị chặn; token cũ sau resend không dùng được.

## 3. Luồng hoạt động

1. Xác minh JWT/email verified
2. hash token
3. tìm lời mời
4. kiểm tra expiry/status/email/role/target
5. trả dữ liệu tối thiểu

## 4. Business Rules

Không trả token hash; không dùng email body; token chỉ phù hợp người được mời. Actor, permission, scope và nhánh thực tế phải hợp lệ; không tin scope client.

## 5. Entity và phụ thuộc

Invitation, Keycloak, Organization, Role. Module sở hữu thực hiện ghi, module khác gọi qua API.

## 6. API

POST /invitations/inspect. Route minh họa dưới /api/v1, internal không public. Mutation xác thực, kiểm tra quyền và version.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Request | InspectInvitationRequest: token |
| Response | InvitationInspectResponse: invitationId,organizationName,scope,roleName,workingStart,workingEnd,status |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Invitation service điều phối Inspect lời mời; repository truy vấn theo ID, status, scope và version; gọi dependencies tại mục 5. Mutation dùng transaction, audit/outbox nếu cần; lock theo thứ tự ổn định, retry idempotent; query filter trước pagination.

## 9. Ngoại lệ và kiểm thử

| Code | HTTP |
| --- | --- |
| TOKEN_INVALID | 400 |
| INVITATION_EXPIRED | 410 |
| EMAIL_MISMATCH | 403 |
| ROLE_INVALID | 409 |

Test: Email khác bị chặn; token cũ sau resend không dùng được. Kiểm tra thêm rollback khi dependency lỗi, actor ngoài nhánh, cạnh tranh và retry với mutation.