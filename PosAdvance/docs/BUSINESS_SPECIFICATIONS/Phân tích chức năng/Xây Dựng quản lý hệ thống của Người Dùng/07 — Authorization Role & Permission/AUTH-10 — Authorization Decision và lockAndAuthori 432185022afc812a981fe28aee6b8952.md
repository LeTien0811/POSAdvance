# AUTH-10 — Authorization Decision và lockAndAuthorize

## Tiến độ triển khai — 11/12/2026

**🟠 CHANGE_REQUIRED · VERIFY: NOT_RUN**

Đã chuyển authority hiện hành sang Work canonical, có group fence và revalidation. DEC-01/02 cần đảm bảo Group INACTIVE chặn toàn bộ cây và Member, kể cả phiên đang hoạt động, nhưng có recovery path đúng actor/quyền. Review toàn bộ caller, lock order, stale authority, role scope/branch và không fallback legacy ALLOW.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md) và các checkpoint Core trước đó; chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Authorization Decision và lockAndAuthorize trong Authorization.

## 2. Ví dụ thực tế

Merchant B cùng role với A vẫn không sửa Order A1; scheduler chậm không cấp quyền quá hạn.

## 3. Luồng hoạt động

1. Resolve JWT/Member
2. kiểm tra account ACTIVE, Context WORKING, term/timezone
3. role/permission active và đúng scope/owner
4. resolve resource thực từ module
5. kiểm tra cùng nhánh
6. lock/recheck ở mutation
7. allow hoặc deny

## 4. Business Rules

Permission không thay thế resource ownership; Group role pool không cấp cross-merchant data mặc định; không Owner bypass; fail closed khi dependency lỗi. Quyết định authorization là điều kiện cần, không đồng nghĩa nghiệp vụ được thực thi nếu Capability Group hoặc readiness không hợp lệ. Luồng thực thi kiểm tra cấu hình sau xác minh scope, giữ nghĩa vụ đã phát sinh. Không coi View/Action do client gửi là bằng chứng quyền.

## 5. Entity và phụ thuộc

Member, Context, Role, Permission, RolePermissionAssignment, GroupMerchantAssignment, MerchantStoreAssignment. Chỉ module sở hữu được ghi dữ liệu.

## 6. API

internal authorize/lockAndAuthorize. Route minh họa dưới /api/v1; internal không public.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | AuthorizationRequest: actorSubject,actionCode,resourceScope,resourceId (resolved server-side) |
| Output | AuthorizationDecision: allowed:Boolean,reasonCode,memberId,workingId,roleId |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Authorization service điều phối Authorization Decision và lockAndAuthorize; repository đọc/khóa theo ID, owner, scope, status và version; gọi API module phụ thuộc ở mục 5. Mutation/audit/history theo transaction; query filter trước count/pagination; retry idempotent.

## 9. Ngoại lệ và kiểm thử

| Error code | HTTP |
| --- | --- |
| ACCOUNT_RESTRICTED | 403 |
| WORKING_EXPIRED | 403 |
| PERMISSION_DENIED | 403 |
| OUT_OF_BRANCH | 403 |
| DEPENDENCY_UNAVAILABLE | 503 |

Test: Merchant B cùng role với A vẫn không sửa Order A1; scheduler chậm không cấp quyền quá hạn. Bổ sung kiểm tra actor ngoài nhánh, dependency failure, cạnh tranh và rollback khi có mutation.