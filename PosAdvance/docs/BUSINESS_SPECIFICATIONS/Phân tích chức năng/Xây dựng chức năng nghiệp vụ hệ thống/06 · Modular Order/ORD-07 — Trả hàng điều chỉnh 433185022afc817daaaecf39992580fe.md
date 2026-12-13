# ORD-07 — Trả hàng/điều chỉnh

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác nhận route/schema/implementation hoặc tuân thủ pháp luật.

</aside>

## 1. Mục đích nghiệp vụ

Trả hàng/điều chỉnh. OrderLine đã thực hiện hợp lệ, lượng/tiền còn được trả, reason và kỳ cho phép.

**Tác nhân:** Actor có quyền return/điều chỉnh, approver nếu policy yêu cầu.

## 2. Ví dụ thực tế

Trả 2/5 chai đã bán có giảm giá; số hoàn dựa trên snapshot gốc, hàng hỏng không tự vào tồn bán.

## 3. Luồng hoạt động

1. Đọc nguồn gốc, quantity fulfilled/returned, price/discount/tax/cost snapshot; xác minh scope và quyền.
2. Nhập lượng trả, lý do, tình trạng hàng; tính số điều chỉnh theo rule và giới hạn còn được trả.
3. Xác nhận/duyệt và ghi return evidence có idempotency, lock/recheck cumulative qty; Inventory bù đúng tình trạng/cost nếu tracked.
4. Finance refund theo payment gốc; nếu external pending giữ nghĩa vụ. Accounting/Invoice nhận evidence điều chỉnh theo luật/kỳ.
5. Giữ nguyên Order gốc, cập nhật projection còn được trả; trả refs và trạng thái riêng.

## 4. Business Rules

ORD-BR-03/08/09; IVT-05; FIN-06; EIV-07. Không trả vượt nguồn, không lấy giá/VAT hiện tại.

Yêu cầu gốc được bảo toàn: Chọn OrderLine gốc, qty còn được trả, lý do và tình trạng; backend tính lại phần được hoàn theo snapshot/discount/tax, ghi return evidence và Inventory bù hợp lệ, Finance refund, Invoice/Accounting adjustment theo rule; giữ nguyên đơn gốc. Test partial return, trả quá lượng, refund trùng, kỳ khóa.

## 5. Entity và phụ thuộc

SalesReturn/Line, OrderLine snapshot, Inventory reversal, Refund, Accounting/Invoice adjustment.

Tham chiếu [06 · Modular Order](../06%20%C2%B7%20Modular%20Order%20433185022afc81598482dfe0280b4dfa.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

createReturn / confirmReturn / requestReturnRefund. Contract logic, method/route/permission code cần đối chiếu source. Xác minh actor, scope, quyền, Capability/readiness trước thao tác, không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | original order/line refs, qty, condition, reason, approval/evidence, key/version |
| Output | returnRef, adjustment totals, stock/refund/invoice refs và statuses |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Order sở hữu return/remaining quantity; module khác tự ghi qua contract; lock và retry theo source; không UPDATE đơn posted.

## 9. Ngoại lệ và kiểm thử

RETURN_EXCEEDS_SOURCE; REFUND_EXCEEDS_PAYMENT; PERIOD_RESTRICTED. Test partial return, duplicate refund, damaged stock, kỳ khóa.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.