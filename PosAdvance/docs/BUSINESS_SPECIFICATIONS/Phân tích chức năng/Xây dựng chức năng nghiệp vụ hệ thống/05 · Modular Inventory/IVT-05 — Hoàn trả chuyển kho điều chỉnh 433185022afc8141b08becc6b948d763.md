# IVT-05 — Hoàn trả/chuyển kho/điều chỉnh

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác nhận route/schema/implementation hoặc tuân thủ pháp luật.

</aside>

## 1. Mục đích nghiệp vụ

Hoàn trả/chuyển kho/điều chỉnh. Movement gốc hoặc chứng cứ kiểm kê/chuyển kho đã xác nhận; quyền và kỳ cho phép.

**Tác nhân:** Stock/Order consumer với chứng cứ return/transfer/adjustment hợp lệ.

## 2. Ví dụ thực tế

Khách trả hai chai của lần bán trước; hàng hỏng vào trạng thái không bán được, cost theo nguồn gốc chứ không theo giá nhập hôm nay.

## 3. Luồng hoạt động

1. Xác minh operation type, scope, source refs, qty còn có thể bù và reason.
2. Đối với return, xác định lot/tình trạng và cost gốc; đối với transfer giữ source cost và chặng in-transit; adjustment dùng count evidence.
3. Khóa các balance/lot liên quan theo thứ tự nhất quán, recheck remaining và kỳ.
4. Tạo movement bù/chuyển/điều chỉnh có liên kết; cập nhật lượng/giá trị đúng phạm vi, không sửa movement gốc.
5. Trả chứng cứ cho module nguồn và Accounting; đối soát chênh lệch rounding theo policy.

## 4. Business Rules

INV-BR-03/05/06/08; STK-04/05/06; ORD-07. Không tự đưa hàng trả hỏng vào tồn bán.

Yêu cầu gốc được bảo toàn: Nhận chứng cứ Stock/Order, tham chiếu movement gốc, giới hạn lượng và cost, ghi bù/chuyển đúng Store; không sửa movement cũ. Test partial return, transfer in-transit, không nhân giá trị.

## 5. Entity và phụ thuộc

Movement/reversal link, Balance/Lot, transfer/count/return source, valuation evidence.

Tham chiếu [05 · Modular Inventory](../05%20%C2%B7%20Modular%20Inventory%20433185022afc81e1b71edbf782a52b1f.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

postReturn / postTransferMovement / postAdjustment. Contract logic, method/route/permission code cần đối chiếu source. Xác minh actor, scope, quyền, Capability/readiness trước thao tác, không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | operation/source refs, store/product, baseQty, condition, original cost/lot evidence, key |
| Output | movement refs, cost evidence, balance/lot result, discrepancy |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Inventory kiểm tra cumulative compensated qty và idempotency; source sở hữu approval; bù posted bằng entry mới.

## 9. Ngoại lệ và kiểm thử

RETURN_EXCEEDS_SOURCE; INVALID_EVIDENCE; PERIOD_LOCKED; test partial return, transfer không nhân giá trị, duplicate adjustment, damaged stock.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.