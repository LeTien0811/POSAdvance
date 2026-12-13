# INV-06 — Tra cứu lời mời và pending theo email

## Tiến độ triển khai — 11/12/2026

**🟡 PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

Pending verified email đã hợp nhất Group vào session; search/detail Group có source; review pagination, scope và UI quản trị.

DEC-05 chỉ loại bỏ lời mời/liên kết Merchant/Store từ tổ chức ngoài; Invitation nhân viên vẫn thuộc scope. DEC-02 yêu cầu chặn thao tác khi Group cha INACTIVE; review theo nhánh.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** thiết kế nghiệp vụ; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Tra cứu lời mời và pending theo email trong Invitation.

## 2. Ví dụ thực tế

Count không lộ nhánh; pending email chỉ trả đúng người.

## 3. Luồng hoạt động

1. Resolve actor
2. lọc nhánh/sender theo quyền
3. filter trước pagination; pending email chỉ theo email verified
4. loại hết hạn và trạng thái không hợp lệ

## 4. Business Rules

Không lộ token/recipient ngoài nhánh; truy vấn theo Group/Merchant/Store dùng scope+target. Actor, permission, scope và nhánh thực tế phải hợp lệ; không tin scope client.

## 5. Entity và phụ thuộc

Invitation, Authorization, Keycloak, Organization. Module sở hữu thực hiện ghi, module khác gọi qua API.

## 6. API

GET /invitations; /invitations/{id}; internal getPendingInvitationsByEmail/getByIds. Route minh họa dưới /api/v1, internal không public. Mutation xác thực, kiểm tra quyền và version.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Request | InvitationFilter: senderId?,scope?,targetId?,status?,page,size; verifiedEmail internal |
| Response | InvitationPage: items[invitationId,scope,targetId,roleId,status,workingStart,workingEnd],total,page,size |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Invitation service điều phối Tra cứu lời mời và pending theo email; repository truy vấn theo ID, status, scope và version; gọi dependencies tại mục 5. Mutation dùng transaction, audit/outbox nếu cần; lock theo thứ tự ổn định, retry idempotent; query filter trước pagination.

## 9. Ngoại lệ và kiểm thử

| Code | HTTP |
| --- | --- |
| OUT_OF_BRANCH | 403 |
| INVITATION_NOT_FOUND | 404 |
| VALIDATION_ERROR | 400 |

Test: Count không lộ nhánh; pending email chỉ trả đúng người. Kiểm tra thêm rollback khi dependency lỗi, actor ngoài nhánh, cạnh tranh và retry với mutation.