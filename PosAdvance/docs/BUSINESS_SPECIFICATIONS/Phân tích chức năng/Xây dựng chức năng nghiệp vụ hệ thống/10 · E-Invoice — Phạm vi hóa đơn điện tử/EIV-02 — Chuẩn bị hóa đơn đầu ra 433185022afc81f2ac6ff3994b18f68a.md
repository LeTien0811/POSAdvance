# EIV-02 — Chuẩn bị hóa đơn đầu ra

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic; pháp lý cần kiểm chứng điều khoản trước kích hoạt production, không xác nhận source hoặc compliance.

</aside>

## 1. Mục đích nghiệp vụ

Chuẩn bị hóa đơn đầu ra. Invoice profile READY; source đủ điều kiện lập theo luật/loại giao dịch; source coverage chưa bị dùng vượt mức.

**Tác nhân:** Actor có quyền lập hóa đơn hoặc Order/Stock/Service consumer.

## 2. Ví dụ thực tế

Đơn hàng đã giao có nghĩa vụ lập hóa đơn; backend dùng giá/thuế snapshot, không lấy VAT hiện tại của Product.

## 3. Luồng hoạt động

1. Xác minh actor/consumer, chủ thể, scope, loại nguồn và recognition evidence; resolve thời điểm lập theo rule hiệu lực.
2. Đọc source lines, unit/qty/net/discount/tax, seller/buyer theo loại hóa đơn; kiểm tra trường bắt buộc.
3. Kiểm tra source coverage, quantity đã xuất và điều kiện gom nếu yêu cầu; chỉ gom khi rule hợp lệ và không vượt mốc bắt buộc.
4. Validate totals, rounding và tax treatment theo phương pháp; không dùng cost hoặc sửa snapshot tùy ý.
5. Tạo draft có source coverage và rule revision; hiển thị preview/blockers, chưa issued; recheck khi submit.

## 4. Business Rules

EIV-BR-01–04; TAX-BR-02/03; ORD-BR-03/09. Không mặc định lập lúc thu tiền hoặc gom cuối tháng.

Yêu cầu gốc được bảo toàn: Xác minh nghĩa vụ, thời điểm và source coverage; chọn loại hóa đơn phù hợp, dữ liệu seller/buyer theo rule, snapshot line/tax/discount, validate tổng; gom source chỉ khi hợp lệ; draft chưa issued. Test nguồn đã xuất, cross-taxpayer, thiếu VAT rule, gom không đủ điều kiện.

## 5. Entity và phụ thuộc

Invoice/InvoiceLine snapshot, source coverage, InvoiceProfile, Order/Stock/Service evidence, Tax rule.

Tham chiếu [10 · E-Invoice — Phạm vi hóa đơn điện tử](../10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD%20433185022afc815093fbee458271bfe2.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

prepareOutgoingInvoice / validateInvoiceDraft. Contract logic, method/route/permission code cần đối chiếu source. Backend xác minh actor hoặc consumer, scope, quyền, Capability/readiness; không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | source refs/lines, invoice type, buyer data theo rule, aggregation request nếu hợp lệ, key |
| Output | invoiceDraftRef/version, line/tax totals, source coverage, validation blockers |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

E-Invoice service đọc source public contract, kiểm tra coverage và scope; giữ snapshot và version; không tính lại master.

## 9. Ngoại lệ và kiểm thử

SOURCE_NOT_ELIGIBLE; SOURCE_ALREADY_INVOICED; AGGREGATION_NOT_ALLOWED; TAX_RULE_INVALID. Test cross-taxpayer, thiếu rule, duplicate coverage, gom sai điều kiện.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.