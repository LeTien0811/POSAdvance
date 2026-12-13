# IVT-03 — Nhập và valuation

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác nhận route/schema/implementation hoặc tuân thủ pháp luật.

</aside>

## 1. Mục đích nghiệp vụ

Nhập và valuation. Phiếu hợp lệ, Store READY hoặc opening setup được phép, kỳ hợp lệ và valuation policy đã chọn.

**Tác nhân:** Stock consumer từ phiếu nhập/opening đã xác nhận.

## 2. Ví dụ thực tế

Nhập 240 chai có chứng cứ; bình quân di động nếu cấu hình áp dụng phải cập nhật lượng và giá trị cùng lúc.

## 3. Luồng hoạt động

1. Xác minh source/line, idempotency, đơn vị/factor, qty, lot/cost evidence và policy hiệu lực.
2. Khóa balance/lot theo scope; kiểm tra kỳ và không trùng movement nguồn.
3. Tạo/cập nhật lot theo nguồn nhập, ghi receipt movement bất biến và tăng baseQty/value.
4. Tính valuation đúng policy đã duyệt; với bình quân di động dùng tổng giá trị/tổng lượng tương ứng, không suy từ giá bán.
5. Commit cùng voucher nội bộ; trả lot/movement/cost refs cho Stock/Accounting; rollback nếu lỗi.

## 4. Business Rules

INV-BR-01/03/04/05/06/08; STK-BR-02/03. Không tính lại kỳ khóa hoặc tự tạo lô giả.

Yêu cầu gốc được bảo toàn: Nhận posted receipt evidence từ Stock, validate đơn vị/lot, lock scope, ghi movement và cập nhật balance/valuation cùng transaction; trả cost evidence. Test 240 chai, WAC weighted value, rollback và duplicate source.

## 5. Entity và phụ thuộc

Balance, Lot, Movement, ValuationPolicy/evidence, StockVoucher/Line, ProductUnit.

Tham chiếu [05 · Modular Inventory](../05%20%C2%B7%20Modular%20Inventory%20433185022afc81e1b71edbf782a52b1f.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

postReceipt / postOpeningMovement. Contract logic, method/route/permission code cần đối chiếu source. Xác minh actor, scope, quyền, Capability/readiness trước thao tác, không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | receipt source/line, store/product, unit/factor/baseQty, cost, lot evidence, policy/period, key |
| Output | movementRef, lotRef, balance/value, valuation evidence |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Inventory sở hữu movement/balance; lock và unique source/purpose; Stock giữ voucher, gọi cùng transaction nội bộ.

## 9. Ngoại lệ và kiểm thử

DUPLICATE_SOURCE; INVALID_COST; INVALID_LOT; PERIOD_LOCKED. Test 240 chai, WAC weighted value, duplicate source, rollback giữa movement/balance.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.