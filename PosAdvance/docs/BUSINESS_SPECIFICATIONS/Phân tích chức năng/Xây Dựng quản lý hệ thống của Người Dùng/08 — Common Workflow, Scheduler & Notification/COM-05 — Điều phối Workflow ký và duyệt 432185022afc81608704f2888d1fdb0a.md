# COM-05 — Điều phối Workflow ký và duyệt

## Tiến độ triển khai — 11/12/2026

**🟠 CHANGE_REQUIRED · VERIFY: NOT_RUN**

Có Workflow scope Group thật, revision/signature, correction, lý do, queue và đồng bộ hủy. DEC-03 bổ sung ngoại lệ duyệt riêng bởi người lập là quản lý cao nhất; DEC-04 bổ sung hủy APPROVED chưa APPLIED; cần chỉnh workflow/source đồng bộ.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Điều phối Workflow ký và duyệt trong Common.

## 2. Ví dụ thực tế

Sửa nội dung invalidates signature; người lập không tự duyệt.

## 3. Luồng hoạt động

1. Freeze business revision
2. tạo workflow theo policy
3. xác minh actor và branch mỗi bước
4. ghi receipt
5. business module kiểm tra receipt trước apply/send
6. outbox nếu cần

## 4. Business Rules

Workflow không tự cấp quyền; không double source of truth; phân tách người lập/ký/duyệt; thiếu approver fail closed.

## 5. Entity và phụ thuộc

Workflow, Renewal, Invitation, Authorization, Audit. Chỉ module sở hữu được ghi dữ liệu.

## 6. API

internal submit/sign/approve workflow adapter. Route minh họa dưới /api/v1; internal không public.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | WorkflowCommand: businessType,businessId,revision,actorId,decision,contentHash |
| Output | WorkflowReceipt: workflowId,state,revision,decisionAt |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Common service điều phối Điều phối Workflow ký và duyệt; repository đọc/khóa theo ID, owner, scope, status và version; gọi API module phụ thuộc ở mục 5. Mutation/audit/history theo transaction; query filter trước count/pagination; retry idempotent.

## 9. Ngoại lệ và kiểm thử

| Error code | HTTP |
| --- | --- |
| APPROVER_INVALID | 403 |
| SIGNATURE_REQUIRED | 409 |
| WORKFLOW_STATE_INVALID | 409 |

Test: Sửa nội dung invalidates signature; người lập không tự duyệt. Bổ sung kiểm tra actor ngoài nhánh, dependency failure, cạnh tranh và rollback khi có mutation.
## Bổ sung IAM-RBAC-02 ngày 13/12/2026

**APPROVED — IMPLEMENTATION_PENDING.** D01 bắt buộc requester khác checker theo canonical subject cho System Staff. Không áp dụng ngoại lệ review của renewal. Workflow APPLIED chỉ xác nhận intent, activation cần provider evidence.

[Đặc tả triển khai](../../../../../../../06_TASK_MANAGEMENT/TASK_REPORTS/IAM-RBAC-02/06_APPROVAL_AND_WORKFLOW_CONTRACT.md)
