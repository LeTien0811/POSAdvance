# DOC-05 — Điều chỉnh/thay thế

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic; pháp lý cần kiểm chứng điều khoản trước kích hoạt production, không xác nhận source hoặc compliance.

</aside>

## 1. Mục đích nghiệp vụ

Điều chỉnh/thay thế. Document gốc, căn cứ sửa sai từ source module, kỳ và quy định áp dụng cho phép.

**Tác nhân:** Actor có quyền điều chỉnh chứng từ, module nguồn hoặc approver hợp lệ.

## 2. Ví dụ thực tế

Phiếu đã phát hành sai nội dung được thay thế/điều chỉnh bằng hồ sơ mới có liên kết với bản gốc.

## 3. Luồng hoạt động

1. Đọc hồ sơ gốc, trạng thái, sourceRef và correction chain; xác minh scope/quyền.
2. Xác định loại sửa sai và bằng chứng từ module nguồn; không tự sửa số liệu kế toán/thuế/tồn tại Document.
3. Validate lý do, kỳ, approval và trường bắt buộc; lập draft correction liên kết original và dữ liệu đã xác nhận.
4. Phát hành/ký qua DOC-03 theo điều kiện áp dụng; retry idempotent.
5. Giữ original artifact, revision và audit; trả chain cho tra cứu, không ghi đè hoặc xóa lịch sử.

## 4. Business Rules

DOC-BR-03/05/06/07; sửa sai hóa đơn thuộc EIV-07; Document chỉ lưu hồ sơ và evidence.

Yêu cầu gốc được bảo toàn: Nhận nghiệp vụ sửa sai đã xác minh, tạo hồ sơ mới liên kết bản gốc, reason và thời điểm; giữ original, không đổi lịch sử. Test retry, kỳ khóa, không ghi đè file.

## 5. Entity và phụ thuộc

BusinessDocument, correction link, original snapshot/artifact, source adjustment, Accounting period nếu áp dụng.

Tham chiếu [09 · Modular Document](../09%20%C2%B7%20Modular%20Document%20433185022afc81718d4aed4b61502ca1.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

prepareDocumentCorrection / issueCorrectionDocument. Contract logic, method/route/permission code cần đối chiếu source. Backend xác minh actor hoặc consumer, scope, quyền, Capability/readiness; không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | originalDocumentRef, correction type, source correction ref, reason/evidence, expectedVersion/key |
| Output | correctionRef, original link, status, artifact/evidence refs |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Document kiểm tra chain và idempotency, source module xác nhận correction; giữ immutable original; không ghi repository source.

## 9. Ngoại lệ và kiểm thử

CORRECTION_NOT_ALLOWED; SOURCE_EVIDENCE_MISSING; PERIOD_RESTRICTED. Test retry, bản gốc không đổi, sai scope, kỳ khóa xử lý theo rule.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.