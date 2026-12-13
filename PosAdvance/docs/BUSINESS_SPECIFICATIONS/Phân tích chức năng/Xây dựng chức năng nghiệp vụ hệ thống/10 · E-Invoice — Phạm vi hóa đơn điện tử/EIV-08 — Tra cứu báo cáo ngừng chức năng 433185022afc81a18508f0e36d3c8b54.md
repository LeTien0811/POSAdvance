# EIV-08 — Tra cứu/báo cáo/ngừng chức năng

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic; pháp lý cần kiểm chứng điều khoản trước kích hoạt production, không xác nhận source hoặc compliance.

</aside>

## 1. Mục đích nghiệp vụ

Tra cứu/báo cáo/ngừng chức năng. Scope/chủ thể và quyền hợp lệ; report type/period xác định; với ngừng cần quyền cấu hình Group.

**Tác nhân:** Actor có quyền tra cứu/báo cáo hoặc Group actor quản trị ngừng chức năng.

## 2. Ví dụ thực tế

Quản lý đối chiếu đơn cần hóa đơn với hóa đơn thật đã phát hành; còn submission UNKNOWN thì không tắt chức năng để bỏ nghĩa vụ.

## 3. Luồng hoạt động

1. Lọc invoice theo scope/date/type/status trước count/page; hiển thị issued chỉ khi có evidence phù hợp.

## 4. Business Rules

Đọc hồ sơ gốc, QR/tra cứu từ thông tin thật; phân biệt phiếu POS mẫu, pending/rejected/unknown và invoice issued.|Đối chiếu source coverage, VAT và Accounting evidence; chỉ rõ missing/duplicate/mismatch, không tự sửa nguồn.|Export báo cáo và hồ sơ theo quyền; báo cáo pháp định dùng mẫu/rule đã xác minh, không giả đã nộp.|Nếu ngừng, kiểm tra nghĩa vụ pháp lý, pending/unknown và correction/reconciliation; xử lý blockers, recheck tại Group mutation.|Giữ lịch sử, truy cập và sửa sai hợp lệ; bật lại cần xác minh readiness.

Yêu cầu gốc được bảo toàn: Lọc scope/date/type/status; tải hồ sơ và QR thật; đối chiếu source coverage, VAT và Accounting, chỉ báo đã phát hành có evidence; chặn ngừng khi obligation chưa xử lý, giữ lịch sử. Test missing invoice, duplicate coverage, cross-store, no fake CQT.

## 5. Entity và phụ thuộc

EIV-BR-01/04–08; GRP-06; Capability không miễn nghĩa vụ hóa đơn.

Tham chiếu [10 · E-Invoice — Phạm vi hóa đơn điện tử](../10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD%20433185022afc815093fbee458271bfe2.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

Invoice/source coverage, Tax/Accounting evidence, Document artifact, provider reconciliation, Group Capability.. Contract logic, method/route/permission code cần đối chiếu source. Backend xác minh actor hoặc consumer, scope, quyền, Capability/readiness; không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | queryInvoices / reconcileInvoiceCoverage / checkInvoiceShutdownImpact |
| Output | profile/scope, filter/page/period, report type, capability action nếu ngừng |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

scoped invoice page/report, discrepancies, unresolved obligations, shutdown blockers

## 9. Ngoại lệ và kiểm thử

E-Invoice query lọc scope trước aggregate; Group sở hữu cấu hình, E-Invoice cung cấp impact; không xóa hồ sơ khi tắt.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.