# DOC-04 — Tra cứu/tải/in và kiểm tra toàn vẹn

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic; pháp lý cần kiểm chứng điều khoản trước kích hoạt production, không xác nhận source hoặc compliance.

</aside>

## 1. Mục đích nghiệp vụ

Tra cứu/tải/in và kiểm tra toàn vẹn. Document thuộc scope hợp lệ, permission theo mục đích và artifact còn truy cập được.

**Tác nhân:** Actor có quyền tra cứu, tải/in hoặc kiểm tra toàn vẹn đúng phạm vi.

## 2. Ví dụ thực tế

Kế toán tải bản gốc phiếu đã phát hành; nếu hash không khớp, hệ thống cảnh báo thay vì tạo hash mới để hợp thức hóa.

## 3. Luồng hoạt động

1. Xác minh actor, scope, loại chứng từ và permission trước query/count/page hoặc download.
2. Đọc snapshot/template revision và metadata artifact gốc; không render lại từ master hiện tại để thay bản gốc.
3. Kiểm tra hash/chữ ký theo loại và khả năng xác minh; mismatch hoặc evidence thiếu được hiển thị đúng trạng thái.
4. Nếu hợp lệ, trả link tải có kiểm soát hoặc dữ liệu in; phiếu mẫu không gắn mã CQT giả, không lộ cost/secret.
5. Audit download/in nếu cần; lỗi toàn vẹn chuyển DOC-06, không tự sửa hash/file.

## 4. Business Rules

DOC-BR-02/04/07; quyền xem không mặc nhiên quyền tải mọi file; hash khớp không tự chứng minh compliance.

Yêu cầu gốc được bảo toàn: Kiểm tra quyền và scope, đọc snapshot/file gốc, verify hash/signature phù hợp; mismatch cảnh báo và chặn sử dụng như bản hợp lệ, không tự ghi hash mới. Test tampered file, unauthorized download, phiếu mẫu không thành invoice.

## 5. Entity và phụ thuộc

BusinessDocument, Artifact metadata/hash, signature evidence, access/audit; Invoice evidence nếu liên quan.

Tham chiếu [09 · Modular Document](../09%20%C2%B7%20Modular%20Document%20433185022afc81718d4aed4b61502ca1.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

queryDocuments / getDocumentDetail / verifyArtifact / downloadDocument. Contract logic, method/route/permission code cần đối chiếu source. Backend xác minh actor hoặc consumer, scope, quyền, Capability/readiness; không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | documentRef hoặc filters/page, action/purpose, verified scope |
| Output | scoped metadata/snapshot, integrity verification result, authorized file reference |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Document query lọc phạm vi trước aggregate; storage access controlled; verification read-only, không overwrite metadata.

## 9. Ngoại lệ và kiểm thử

NOT_FOUND; ACCESS_DENIED; INTEGRITY_MISMATCH; ARTIFACT_UNAVAILABLE. Test file tampered, unauthorized download, lịch sử snapshot, phiếu mẫu khác invoice.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.