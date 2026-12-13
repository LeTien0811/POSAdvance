# COM-07 — Keycloak và đồng bộ Identity

## Tiến độ triển khai — 11/12/2026

**🟠 CHANGE_REQUIRED · VERIFY: NOT_RUN**

Có live verified identity và IAM outbox theo các báo cáo; chưa xác minh Keycloak/provider, caller, retry. DEC-02 cần xác minh session/revocation/deny truy cập của Member thuộc Group bị đình chỉ, không tự disable identity toàn cục nếu chưa có policy.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Keycloak và đồng bộ Identity trong Common.

## 2. Ví dụ thực tế

JWT còn hạn nhưng local inactive bị deny; retry outbox không duplicate.

## 3. Luồng hoạt động

1. Verify JWT issuer/signature/expiry
2. xác minh live subject/email
3. dùng verified identity cho getMe/accept/setup
4. local restriction kiểm tra mỗi nghiệp vụ
5. outbox desired state nếu contract cần

## 4. Business Rules

Không khóa Keycloak toàn hệ thống chỉ vì Merchant khóa Member; source native Store/provenance cần đối chiếu; fail closed khi identity không xác minh.

## 5. Entity và phụ thuộc

Keycloak, Membership, native Store identity, Outbox. Chỉ module sở hữu được ghi dữ liệu.

## 6. API

internal verifyIdentity/desiredState. Route minh họa dưới /api/v1; internal không public.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | IdentityCommand: issuer,subject,operationId; desiredState? |
| Output | VerifiedIdentity: subject,email,emailVerified; SyncResult: state |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Common service điều phối Keycloak và đồng bộ Identity; repository đọc/khóa theo ID, owner, scope, status và version; gọi API module phụ thuộc ở mục 5. Mutation/audit/history theo transaction; query filter trước count/pagination; retry idempotent.

## 9. Ngoại lệ và kiểm thử

| Error code | HTTP |
| --- | --- |
| AUTH_INVALID | 401 |
| EMAIL_NOT_VERIFIED | 403 |
| IDENTITY_UNAVAILABLE | 503 |

Test: JWT còn hạn nhưng local inactive bị deny; retry outbox không duplicate. Bổ sung kiểm tra actor ngoài nhánh, dependency failure, cạnh tranh và rollback khi có mutation.