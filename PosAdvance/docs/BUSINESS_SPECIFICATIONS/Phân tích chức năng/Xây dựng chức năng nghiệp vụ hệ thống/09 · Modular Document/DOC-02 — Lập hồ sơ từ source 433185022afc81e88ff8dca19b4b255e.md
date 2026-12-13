# DOC-02 — Lập hồ sơ từ source

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic; pháp lý cần kiểm chứng điều khoản trước kích hoạt production, không xác nhận source hoặc compliance.

</aside>

## 1. Mục đích nghiệp vụ

Lập hồ sơ từ source. Source đúng scope và đạt trạng thái cho phép lập loại chứng từ; template revision hợp lệ.

**Tác nhân:** Actor lập chứng từ hoặc consumer từ Stock/Finance/Order/Accounting được authorized.

## 2. Ví dụ thực tế

Phiếu nhập đã xác nhận được render từ snapshot lượng và giá trị; người lập không tự chỉnh tổng tiền trên mẫu.

## 3. Luồng hoạt động

1. Xác minh actor/consumer, sourceRef và loại chứng từ; đọc dữ liệu source qua public contract, không đọc repository chéo.
2. Kiểm tra trạng thái source, dữ liệu bắt buộc, chủ thể và template revision phù hợp.
3. Tạo snapshot gồm dữ liệu được phép, provenance và template revision; phân biệt phiếu tính tiền mẫu với chứng từ chính thức.
4. Render preview/draft, lưu ref và audit; không tự tính lại giá/thuế/tồn/journal hoặc nhận amount client thay source.
5. Nếu source thay đổi trước phát hành, revalidate và lập revision hợp lệ; đã issued dùng DOC-05.

## 4. Business Rules

DOC-BR-01–03/07; source sở hữu số liệu; draft không tạo movement/journal hoặc nghĩa vụ giả.

Yêu cầu gốc được bảo toàn: Actor/consumer có quyền và scope; xác minh source, snapshot, template version, loại chứng từ; tạo draft/render preview; không tính lại số liệu. Test source draft chưa đủ điều kiện, giả amount, cross-scope.

## 5. Entity và phụ thuộc

BusinessDocument draft/snapshot, DocumentTemplate/Revision, source evidence từ Stock/Finance/Order/Accounting.

Tham chiếu [09 · Modular Document](../09%20%C2%B7%20Modular%20Document%20433185022afc81718d4aed4b61502ca1.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

createDocumentFromSource / renderDraftPreview. Contract logic, method/route/permission code cần đối chiếu source. Backend xác minh actor hoặc consumer, scope, quyền, Capability/readiness; không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | source type/ref, document type, templateRef nếu được chọn, metadata được phép, key |
| Output | draftRef, template revision, preview ref, snapshot/validation status |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Document service lấy projection có scope, kiểm tra source status và idempotency; renderer chỉ sử dụng snapshot đã xác minh.

## 9. Ngoại lệ và kiểm thử

SOURCE_NOT_ELIGIBLE; TEMPLATE_INVALID; REQUIRED_DATA_MISSING; OUT_OF_SCOPE. Test draft source chưa đủ điều kiện, giả amount, retry, không lộ cost trên phiếu khách.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.