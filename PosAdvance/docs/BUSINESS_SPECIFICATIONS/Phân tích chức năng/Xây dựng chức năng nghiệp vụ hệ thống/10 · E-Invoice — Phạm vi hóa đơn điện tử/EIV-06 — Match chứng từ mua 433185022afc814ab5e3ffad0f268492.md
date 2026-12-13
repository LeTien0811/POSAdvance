# EIV-06 — Match chứng từ mua

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic; pháp lý cần kiểm chứng điều khoản trước kích hoạt production, không xác nhận source hoặc compliance.

</aside>

## 1. Mục đích nghiệp vụ

Match chứng từ mua. Incoming invoice đã tiếp nhận, source receipt/obligation hợp lệ và cùng chủ thể, quyền đối soát.

**Tác nhân:** Actor có quyền đối soát hóa đơn mua và phiếu nhập/công nợ.

## 2. Ví dụ thực tế

Một hóa đơn hợp lệ bao gồm nhiều phiếu nhập của cùng nhà cung cấp; kế toán xác nhận match từng dòng, chênh lệch chờ xử lý.

## 3. Luồng hoạt động

1. Đọc invoice snapshot và trạng thái xác minh; tìm phiếu nhập/công nợ đúng scope, supplier và thời điểm.
2. Đối chiếu product/source lines, đơn vị/lượng, cost, VAT và tổng tiền; không tự match khi mơ hồ.
3. Đề xuất hoặc nhập mapping line/quantity/amount, cho phép nhiều receipt khi hợp lệ; kiểm tra coverage còn chưa match.
4. Actor xác nhận mapping, recheck version và cumulative allocation, ghi evidence idempotent; mismatch giữ blocker và lý do.
5. Gửi evidence cho Accounting/Finance khi điều kiện hợp lệ; không tự ghi VAT khấu trừ hoặc sửa phiếu nhập.

## 4. Business Rules

EIV-BR-06; ACC-BR-03/07; match không đồng nghĩa đã đủ điều kiện khấu trừ.

Yêu cầu gốc được bảo toàn: Chọn phiếu nhập/obligation đúng chủ thể và supplier, đối chiếu line/qty/cost/tax, xác nhận mapping có quyền; chênh lệch không tự ghi sổ, gửi evidence hợp lệ Accounting. Test một invoice nhiều receipt hợp lệ, match trùng, giá lệch.

## 5. Entity và phụ thuộc

Incoming InvoiceLine, StockVoucher/Line, Finance payable obligation, match evidence, Accounting/Tax.

Tham chiếu [10 · E-Invoice — Phạm vi hóa đơn điện tử](../10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD%20433185022afc815093fbee458271bfe2.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

proposeIncomingInvoiceMatch / confirmInvoiceMatch / reconcileMismatch. Contract logic, method/route/permission code cần đối chiếu source. Backend xác minh actor hoặc consumer, scope, quyền, Capability/readiness; không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | invoice/receipt/obligation refs, line allocation, amount/qty, evidence, expectedVersion/key |
| Output | match refs, matched/remaining coverage, discrepancies, validation status |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

E-Invoice sở hữu match evidence, source Stock/Finance cung cấp projection; kiểm tra scope/unique allocations và revalidation trước commit.

## 9. Ngoại lệ và kiểm thử

MATCH_AMBIGUOUS; SUPPLIER_MISMATCH; COVERAGE_EXCEEDED; AMOUNT_MISMATCH. Test nhiều receipt hợp lệ, match trùng, giá lệch, cross-taxpayer.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.