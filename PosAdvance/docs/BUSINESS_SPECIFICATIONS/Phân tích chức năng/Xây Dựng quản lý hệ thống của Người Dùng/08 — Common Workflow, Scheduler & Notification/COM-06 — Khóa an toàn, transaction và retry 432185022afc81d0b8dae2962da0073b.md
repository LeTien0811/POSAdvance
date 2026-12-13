# COM-06 — Khóa an toàn, transaction và retry

## Tiến độ triển khai — 11/12/2026

**🟡 PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

Có AuthorizationFenceApi.withinGroup, bulk locks và revalidation; cần rà global lock ordering, stale authority, rollback, retry, idempotency; DEC-01/02/04 bổ sung race đình chỉ/khôi phục và cancel/apply.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Khóa an toàn, transaction và retry trong Common.

## 2. Ví dụ thực tế

Đổi role không chen vào write đã authorize; retry không lặp audit.

## 3. Luồng hoạt động

1. Chặn request mới
2. phối hợp transaction ghi hiện hành bằng fence
3. khóa theo thứ tự cố định
4. recheck context/role/branch
5. mutation + history cùng transaction
6. release
7. retry idempotent

## 4. Business Rules

Không chỉ dựa JWT/frontend logout; batch all-or-nothing theo transaction; failure giữa các phase giữ khóa; external async không mặc định rollback được.

## 5. Entity và phụ thuộc

Membership, Authorization, business modules, Audit/Outbox. Chỉ module sở hữu được ghi dữ liệu.

## 6. API

internal identityFence/authorizationFence. Route minh họa dưới /api/v1; internal không public.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | FenceCommand: memberIds:String[],resourceIds:String[],operationId |
| Output | FenceResult: acquired,operationId |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Common service điều phối Khóa an toàn, transaction và retry; repository đọc/khóa theo ID, owner, scope, status và version; gọi API module phụ thuộc ở mục 5. Mutation/audit/history theo transaction; query filter trước count/pagination; retry idempotent.

## 9. Ngoại lệ và kiểm thử

| Error code | HTTP |
| --- | --- |
| CONCURRENT_MODIFICATION | 409 |
| MEMBER_MUST_BE_INACTIVE | 409 |
| DEPENDENCY_UNAVAILABLE | 503 |

Test: Đổi role không chen vào write đã authorize; retry không lặp audit. Bổ sung kiểm tra actor ngoài nhánh, dependency failure, cạnh tranh và rollback khi có mutation.