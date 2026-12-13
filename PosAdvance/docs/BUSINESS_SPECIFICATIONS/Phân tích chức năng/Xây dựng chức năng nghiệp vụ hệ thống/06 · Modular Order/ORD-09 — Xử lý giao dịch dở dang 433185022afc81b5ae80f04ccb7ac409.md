# ORD-09 — Xử lý giao dịch dở dang

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác nhận route/schema/implementation hoặc tuân thủ pháp luật.

</aside>

## 1. Mục đích nghiệp vụ

Xử lý giao dịch dở dang. Có giao dịch dở dang/pending/unknown với source evidence; quyền và policy recovery hợp lệ.

**Tác nhân:** Actor đối soát được cấp quyền, worker nội bộ theo source context.

## 2. Ví dụ thực tế

Payment provider báo thành công sau lỗi ghi trạng thái; quản lý đối chiếu chứng cứ và hoàn tất phần thiếu, không tạo Order thứ hai.

## 3. Luồng hoạt động

1. Tìm obligation còn mở và source refs theo scope; đọc trạng thái thật của Order/Finance/Inventory/Accounting/Invoice.
2. Phân loại bước thiếu, mismatch, duplicate hoặc unknown; không suy thành công từ timeout.
3. Xác minh bằng chứng và quyết định retry idempotent hoặc compensation hợp lệ; recheck quyền/phiên bản/trạng thái nguồn.
4. Thực thi chỉ bước thiếu qua API module sở hữu; giữ nghĩa vụ nếu chưa giải quyết, không rollback giả side effect ngoài DB.
5. Audit actor/reason/result, đối chiếu tổng và refs; cập nhật trạng thái khi bằng chứng đầy đủ.

## 4. Business Rules

ORD-BR-05/09/10; giữ điều kiện gốc và quyền hiện tại. Không bypass nghĩa vụ do đổi Capability.

Yêu cầu gốc được bảo toàn: Actor có quyền đối soát các obligation chưa hoàn thành; xác minh source evidence, retry idempotent bước thiếu hoặc compensation được phép; không tạo duplicate Order/movement/payment/journal; audit nguyên nhân. Test provider timeout, job replay, config đổi giữa luồng.

## 5. Entity và phụ thuộc

Order obligations/source refs, Finance reconciliation, Inventory movement, Accounting Journal, Invoice evidence.

Tham chiếu [06 · Modular Order](../06%20%C2%B7%20Modular%20Order%20433185022afc81598482dfe0280b4dfa.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

queryUnresolvedOrders / reconcileOrder / retryObligation. Contract logic, method/route/permission code cần đối chiếu source. Xác minh actor, scope, quyền, Capability/readiness trước thao tác, không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | order/obligationRef, verified evidence, recovery action/reason, key/version |
| Output | resolution status, source refs, remaining blockers, audit |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Order điều phối recovery rõ nghiệp vụ, reuse durable job/outbox nếu có; unique source/purpose chống duplicate; không engine chung tùy tiện.

## 9. Ngoại lệ và kiểm thử

EVIDENCE_INCOMPLETE; CONFLICTING_OUTCOME; RETRY_NOT_SAFE. Test timeout, job replay, late success sau cancel, cấu hình đổi giữa luồng.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.