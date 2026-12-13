# REN-06 — Áp dụng gia hạn đúng hạn hoặc trễ

## Tiến độ triển khai — 11/12/2026

**🟠 CHANGE_REQUIRED · VERIFY: NOT_RUN**

Có apply kỳ mới và history cùng transaction, scheduler Group; DEC-04 cần kiểm tra lại CANCEL/APPLY và DEC-02 đình chỉ Group.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** thiết kế nghiệp vụ; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Áp dụng gia hạn đúng hạn hoặc trễ trong Working Renewal.

## 2. Ví dụ thực tế

Retry trả cùng newWorkingId; có việc mới không gia hạn; history lỗi rollback.

## 3. Luồng hoạt động

1. Khóa identity/kỳ/đơn
2. kiểm tra signed+approved, role, tổ chức, slot
3. kết thúc kỳ cũ INACTIVE nếu cần
4. tạo kỳ mới, history cả hai
5. APPLIED
6. commit

## 4. Business Rules

Giữ kỳ cũ; duyệt trễ chỉ khi chưa có PENDING/WORKING mới, không hồi tố quyền; đổi Role phải khóa/drain; không mở khóa unrelated. Actor, permission, scope và nhánh thực tế phải hợp lệ; không tin scope client.

## 5. Entity và phụ thuộc

Renewal, Member, Context, History, Role, Organization, Authorization fence. Module sở hữu thực hiện ghi, module khác gọi qua API.

## 6. API

internal applyRenewal. Route minh họa dưới /api/v1, internal không public. Mutation xác thực, kiểm tra quyền và version.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Request | ApplyRenewalCommand: renewalId,asOf,idempotencyKey |
| Response | ApplyRenewalResult: oldWorkingId,newWorkingId,status,appliedAt |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Working Renewal service điều phối Áp dụng gia hạn đúng hạn hoặc trễ; repository truy vấn theo ID, status, scope và version; gọi dependencies tại mục 5. Mutation dùng transaction, audit/outbox nếu cần; lock theo thứ tự ổn định, retry idempotent; query filter trước pagination.

## 9. Ngoại lệ và kiểm thử

| Code | HTTP |
| --- | --- |
| WORKING_CONFLICT | 409 |
| ROLE_INVALID | 409 |
| SIGNATURE_REQUIRED | 409 |
| RENEWAL_STATE_INVALID | 409 |

Test: Retry trả cùng newWorkingId; có việc mới không gia hạn; history lỗi rollback. Kiểm tra thêm rollback khi dependency lỗi, actor ngoài nhánh, cạnh tranh và retry với mutation.

## 10. Sequence diagram (Mermaid — thiết kế đề xuất)

```mermaid
sequenceDiagram
participant S as Scheduler
participant R as Renewal
participant M as Membership
participant A as Authorization
S->>R: Apply approved renewal
R->>M: Lock identity and old context
R->>R: Check signed and approved revision
R->>A: Revalidate role and organization
alt Eligible
R->>M: End old context and create new period
M->>M: Append both history records
R->>R: Mark APPLIED
R-->>S: Commit with newWorkingId
else Ineligible
R-->>S: Reject apply and retain audit
end
```