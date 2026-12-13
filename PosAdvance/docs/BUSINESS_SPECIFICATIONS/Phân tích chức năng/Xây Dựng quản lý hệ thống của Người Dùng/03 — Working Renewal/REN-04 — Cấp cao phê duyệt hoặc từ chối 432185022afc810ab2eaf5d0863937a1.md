# REN-04 — Cấp cao phê duyệt hoặc từ chối

## Tiến độ triển khai — 11/12/2026

**🟠 CHANGE_REQUIRED · VERIFY: NOT_RUN**

Đã có approval/reject, lý do, return-for-correction; DEC-03 mới: người lập là quản lý cao nhất, không có cấp cao hơn, được tự thực hiện bước duyệt riêng sau khi Member ký. Hiện source báo cáo vẫn chặn trường hợp này; cần thay rule khác creator bằng ngoại lệ có điều kiện, không bỏ kiểm tra chữ ký, branch, quyền và revision. Luồng cũ bên dưới không còn áp dụng tuyệt đối.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** thiết kế nghiệp vụ; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Cấp cao phê duyệt hoặc từ chối trong Working Renewal.

## 2. Ví dụ thực tế

Merchant B không duyệt Store A1; sửa sau ký phải ký lại.

## 3. Luồng hoạt động

1. Actor ACTIVE
2. permission duyệt
3. kiểm tra ancestor cùng nhánh
4. khác creator và subject
5. kiểm tra chữ ký/revision
6. APPROVED hoặc REJECTED
7. audit

## 4. Business Rules

Không tự duyệt; cấp cao nhất chưa có policy fallback thì không bypass; duyệt chưa cấp quyền làm việc. Actor, permission, scope và nhánh thực tế phải hợp lệ; không tin scope client.

## 5. Entity và phụ thuộc

Renewal, Workflow, Context, Authorization, Organization. Module sở hữu thực hiện ghi, module khác gọi qua API.

## 6. API

POST /renewals/{id}/approve; /reject. Route minh họa dưới /api/v1, internal không public. Mutation xác thực, kiểm tra quyền và version.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Request | ApprovalRequest: version,contentHash,reason? |
| Response | RenewalDto: renewalId,status,approvedBy,approvedAt,version |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Working Renewal service điều phối Cấp cao phê duyệt hoặc từ chối; repository truy vấn theo ID, status, scope và version; gọi dependencies tại mục 5. Mutation dùng transaction, audit/outbox nếu cần; lock theo thứ tự ổn định, retry idempotent; query filter trước pagination.

## 9. Ngoại lệ và kiểm thử

| Code | HTTP |
| --- | --- |
| APPROVER_INVALID | 403 |
| OUT_OF_BRANCH | 403 |
| SIGNATURE_REQUIRED | 409 |
| RENEWAL_STATE_INVALID | 409 |

Test: Merchant B không duyệt Store A1; sửa sau ký phải ký lại. Kiểm tra thêm rollback khi dependency lỗi, actor ngoài nhánh, cạnh tranh và retry với mutation.

## 10. Sequence diagram (Mermaid — thiết kế đề xuất)

```mermaid
sequenceDiagram
actor L as Direct manager
actor E as Employee
actor H as Senior manager
participant R as Renewal
participant A as Authorization
L->>R: Create and submit draft
R->>A: Check same workspace and permission
R-->>E: Frozen revision to sign
E->>R: Sign exact revision
R-->>H: Pending approval
H->>R: Approve
R->>A: Check ancestor branch and permission
A-->>R: Decision
R->>R: Record approval if valid
R-->>H: APPROVED or denied
```