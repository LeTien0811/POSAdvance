# DOC-03 — Xác nhận, ký và phát hành

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic; pháp lý cần kiểm chứng điều khoản trước kích hoạt production, không xác nhận source hoặc compliance.

</aside>

## 1. Mục đích nghiệp vụ

Xác nhận, ký và phát hành. Draft hợp lệ, source evidence, template revision, approval và chữ ký theo chế độ áp dụng.

**Tác nhân:** Actor có quyền xác nhận/phát hành/ký; adapter ký số nếu áp dụng.

## 2. Ví dụ thực tế

Hai người cùng yêu cầu phát hành phiếu thu; hệ thống không cấp trùng số, không báo đã ký khi provider timeout.

## 3. Luồng hoạt động

1. Đọc draft/version, xác minh actor, scope, điều kiện source, trường bắt buộc và căn cứ cấp số.
2. Xác nhận approval nếu cần; khóa/recheck uniqueness/idempotency và cấp số theo policy đã xác minh, không tự dùng lại số đã phát hành.
3. Tạo artifact từ snapshot cố định, hash SHA-256 và metadata; ký số theo loại chứng từ nếu cần, không giữ DB lock khi gọi provider.
4. Lưu file/evidence và trạng thái; chỉ xác nhận issued/signed khi đủ chứng cứ, pending/unknown nếu chưa rõ kết quả.
5. Retry/reconcile theo cùng submission ref; audit, trả document ref và kết quả thật, không phát hành bản thứ hai do mất response.

## 4. Business Rules

DOC-BR-02–05/07; hash không thay chữ ký; không giả issued/signed; Document không quyết định trạng thái CQT.

Yêu cầu gốc được bảo toàn: Kiểm tra điều kiện, cấp số đúng policy, approval/signature khi cần, tạo artifact và hash, lưu bằng chứng; chỉ issued khi thành công; retry chống trùng. Test hai request cấp số, signing timeout, file storage lỗi, không fake signed.

## 5. Entity và phụ thuộc

BusinessDocument, document number policy, snapshot/artifact, signature/submission evidence, audit.

Tham chiếu [09 · Modular Document](../09%20%C2%B7%20Modular%20Document%20433185022afc81718d4aed4b61502ca1.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

confirmDocument / issueDocument / requestSignature / reconcileIssuance. Contract logic, method/route/permission code cần đối chiếu source. Backend xác minh actor hoặc consumer, scope, quyền, Capability/readiness; không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | documentRef, expectedVersion, approval/signature evidence nếu có, confirmation/key |
| Output | document status/number, artifact ref/hash, signature evidence/status, blockers |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Document quản lý lifecycle/numbering atomic; adapter ký và storage ngoài DB dùng durable evidence; recheck source/version, reconcile lỗi metadata/file.

## 9. Ngoại lệ và kiểm thử

DOCUMENT_NOT_READY; NUMBER_CONFLICT; SIGNATURE_UNRESOLVED; STORAGE_FAILED. Test hai request cấp số, timeout ký, lỗi storage, retry không trùng, không fake signed.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.