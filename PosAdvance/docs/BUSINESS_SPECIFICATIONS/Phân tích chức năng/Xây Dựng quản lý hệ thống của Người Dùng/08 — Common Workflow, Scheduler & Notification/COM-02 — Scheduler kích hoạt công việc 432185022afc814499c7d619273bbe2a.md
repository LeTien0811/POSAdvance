# COM-02 — Scheduler kích hoạt công việc

## Tiến độ triển khai — 11/12/2026

**🟠 CHANGE_REQUIRED · VERIFY: NOT_RUN**

Có WorkingLifecycleScheduler activation theo local date, Group coverage. Review catch-up, idempotency/multi-instance và đình chỉ Group theo DEC-02.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Scheduler kích hoạt công việc trong Common.

## 2. Ví dụ thực tế

Chạy lại không duplicate; missed midnight được xử lý.

## 3. Luồng hoạt động

1. Chạy 00:00 từng timezone
2. query pending due start <= localDate
3. batch per identity
4. gọi activateWorking
5. ghi kết quả retry

## 4. Business Rules

Catch-up sau downtime; không cấp quyền nếu end đã qua; không chạy trùng trên nhiều instance; scheduler không thay thế auth.

## 5. Entity và phụ thuộc

Membership Context/Member/History, Authorization, Organization. Chỉ module sở hữu được ghi dữ liệu.

## 6. API

internal WorkingActivationScheduler. Route minh họa dưới /api/v1; internal không public.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | JobCommand: asOf:Instant,timezone:String,batchSize:Int,cursor? |
| Output | JobResult: processed,activated,skipped,failed,nextCursor? |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Common service điều phối Scheduler kích hoạt công việc; repository đọc/khóa theo ID, owner, scope, status và version; gọi API module phụ thuộc ở mục 5. Mutation/audit/history theo transaction; query filter trước count/pagination; retry idempotent.

## 9. Ngoại lệ và kiểm thử

| Error code | HTTP |
| --- | --- |
| WORKING_CONFLICT | 409 |
| ROLE_INVALID | 409 |
| DEPENDENCY_UNAVAILABLE | 503 |

Test: Chạy lại không duplicate; missed midnight được xử lý. Bổ sung kiểm tra actor ngoài nhánh, dependency failure, cạnh tranh và rollback khi có mutation.