# COM-04 — Thông báo 70% và email tổng hợp

## Quyết định Owner bổ sung — 11/12/2026

DEC-04 thay yêu cầu email báo hủy bằng ưu tiên thu hồi thông báo cũ. Hủy outbox chưa gửi; đối soát trạng thái gửi chưa rõ; chỉ recall email đã được tiếp nhận nếu provider có contract thực tế hỗ trợ; vô hiệu hóa link/token nếu có. SMTP tiêu chuẩn không bảo đảm recall. Không mặc định gửi thêm email hủy. Fallback khi không thể recall: NEEDS_DECISION. Không làm chậm transaction hủy Renewal. CHANGE_REQUIRED / NOT_RUN.

## Tiến độ triển khai — 11/12/2026

**🟠 CHANGE_REQUIRED · VERIFY: NOT_RUN**

Có mốc 70%, digest theo manager/branch/local date, Group outbox và catch-up kỳ còn hiệu lực; review retry/dedup, scope trước gửi, provider. DEC-04 cần email thông báo hủy APPROVED kèm lý do.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Thông báo 70% và email tổng hợp trong Common.

## 2. Ví dụ thực tế

Store A1 manager chỉ nhận A1; Merchant A digest không có B1; retry không gửi trùng.

## 3. Luồng hoạt động

1. Tìm kỳ có end và progress >=70% theo ngày lịch
2. xác định chưa gửi event của kỳ
3. gửi Member riêng
4. resolve managers active theo scope/permission/branch
5. group theo recipient và chu kỳ
6. enqueue bảng tổng hợp
7. retry

## 4. Business Rules

Không gửi spam mỗi ngày; dedup theo kỳ+recipient+event; không gửi dữ liệu ngoài nhánh; owner không có end bỏ qua; chính sách reminder thêm chưa chốt.

## 5. Entity và phụ thuộc

Context, Member, Authorization, Organization, Notification/Outbox. Chỉ module sở hữu được ghi dữ liệu.

## 6. API

internal RenewalNotificationScheduler. Route minh họa dưới /api/v1; internal không public.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | NotificationJobCommand: asOf,timezone,batchSize,cursor? |
| Output | NotificationJobResult: candidates,memberMessages,managerDigests,failed |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Common service điều phối Thông báo 70% và email tổng hợp; repository đọc/khóa theo ID, owner, scope, status và version; gọi API module phụ thuộc ở mục 5. Mutation/audit/history theo transaction; query filter trước count/pagination; retry idempotent.

## 9. Ngoại lệ và kiểm thử

| Error code | HTTP |
| --- | --- |
| TERM_INVALID | 400 |
| DEPENDENCY_UNAVAILABLE | 503 |
| NOTIFICATION_DELIVERY_FAILED | 503 |

Test: Store A1 manager chỉ nhận A1; Merchant A digest không có B1; retry không gửi trùng. Bổ sung kiểm tra actor ngoài nhánh, dependency failure, cạnh tranh và rollback khi có mutation.

## 10. Sequence diagram (Mermaid — thiết kế đề xuất)

```mermaid
sequenceDiagram
participant S as Scheduler
participant M as Membership
participant A as Authorization
participant N as Notification
S->>M: Find periods crossing 70 percent
M-->>S: Eligible periods
loop Each period
S->>A: Resolve permitted managers in branch
A-->>S: Recipient set
S->>N: Enqueue deduplicated employee email
end
S->>S: Aggregate by manager recipient
S->>N: Enqueue one digest per recipient
N-->>S: Delivery tracking
```