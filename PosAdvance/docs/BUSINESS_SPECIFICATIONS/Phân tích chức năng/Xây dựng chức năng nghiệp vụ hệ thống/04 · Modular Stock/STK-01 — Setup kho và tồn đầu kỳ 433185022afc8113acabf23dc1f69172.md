# STK-01 — Setup kho và tồn đầu kỳ

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác nhận route/schema/implementation hoặc tuân thủ pháp luật.

</aside>

## 1. Mục đích nghiệp vụ

Setup kho và tồn đầu kỳ. Capability kho được chọn; Product tracking, đơn vị, kỳ và valuation phù hợp; chưa tự READY.

**Tác nhân:** Group/Merchant actor có quyền setup; Store actor bổ sung chứng cứ đúng scope.

## 2. Ví dụ thực tế

Bật kho cho cửa hàng đang bán; kiểm kê 100 chai thực tế và giá trị mở sổ có chứng cứ.

## 3. Luồng hoạt động

1. Hướng dẫn quy trình, biểu mẫu và dữ liệu cần theo module/luật đã xác minh.
2. Nhập lượng/giá trị đầu kỳ, lot/quy cách, nguồn chứng cứ theo Store; kiểm tra dữ liệu thiếu, không suy lịch sử bán.
3. Đối chiếu lượng, giá trị, kỳ, phương pháp valuation; xác nhận/phê duyệt nếu áp dụng.
4. Post opening qua Inventory một lần, audit; chỉ xác nhận readiness khi đủ điều kiện.

## 4. Business Rules

STK-BR-01–03/06/07; INV-BR-01/05; không tạo opening giả; lỗi rollback.

Yêu cầu gốc được bảo toàn: Actor có quyền setup; khai đối tượng tracked, đơn vị/lô, số lượng và giá trị đầu kỳ có chứng cứ, chọn phương pháp valuation hợp lệ; kiểm tra đối soát, post opening một lần theo scope; chỉ READY sau thành công. Test thiếu giá trị bắt buộc, retry không nhân đôi, không suy tồn cũ.

## 5. Entity và phụ thuộc

StockVoucher opening, Inventory balance/lot/movement, Product, Group readiness, Accounting period.

Tham chiếu [04 · Modular Stock](../04%20%C2%B7%20Modular%20Stock%20433185022afc81c19666e3fd68fb6649.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

prepareOpening / postOpening / confirmStockReadiness. Contract logic, method/route/permission code cần đối chiếu source. Xác minh actor, scope, quyền, Capability/readiness trước thao tác, không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | store verified, opening lines, unit/factor/qty, value/lot evidence, period, idempotency key |
| Output | openingVoucher, movement refs, readiness/blockers |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Stock service sở hữu chứng từ, Inventory sở hữu balance/valuation; kiểm tra duplicate opening và khóa scope/period trước commit.

## 9. Ngoại lệ và kiểm thử

OPENING_INCOMPLETE; DUPLICATE_OPENING; PERIOD_LOCKED; test retry không nhân đôi, thiếu chứng cứ chặn ready.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.