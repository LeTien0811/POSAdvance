# ORD-03 — Thanh toán và giao ngay

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác nhận route/schema/implementation hoặc tuân thủ pháp luật.

</aside>

## 1. Mục đích nghiệp vụ

Thanh toán và giao ngay. Order/quote được xác nhận hợp lệ, tiền và phương thức được xác minh, hàng tracked có thể xuất.

**Tác nhân:** Thu ngân có quyền checkout/thu tiền và consumer nội bộ được authorized.

## 2. Ví dụ thực tế

Bán ngay một chai nước, khách trả tiền mặt; chỉ hoàn tất sau khi các bước bắt buộc thực hiện thành công. Provider timeout không tự báo đã thu.

## 3. Luồng hoạt động

1. Revalidate order, amount và nghĩa vụ; phân biệt tiền mặt thực nhận với payment intent bên ngoài.
2. Với tiền mặt nội bộ, ghi Finance và thực thi fulfillment/Inventory bắt buộc nhất quán; không check/trừ kho nếu không áp dụng.
3. Với provider, tạo/đọc intent idempotent, nhận verified success hoặc pending/unknown; không giữ DB lock khi gọi provider.
4. Commit phần fulfillment và cost evidence, cập nhật payment/fulfillment/order riêng; tạo yêu cầu ghi sổ/hóa đơn đúng mốc áp dụng.
5. Nếu tiền ngoài DB đã thu nhưng xuất lỗi, lưu nghĩa vụ reconcile/giao/refund theo policy, không giả hoàn tất; trả phiếu mẫu hoặc invoice thật nếu đã có.

## 4. Business Rules

ORD-BR-01/04/05/09/10; FIN-04/05; IVT-04. Không paid từ client callback, không tự hồi sinh đơn hủy.

Yêu cầu gốc được bảo toàn: Xác nhận tiền mặt thực nhận hoặc payment provider verified; thực thi xuất hàng tracked đúng lượng, cost evidence, fulfillment và payment nội bộ nhất quán; ghi nhận yêu cầu Accounting/Invoice theo mốc áp dụng; trả phiếu mẫu hoặc tham chiếu hóa đơn thật khi có. Provider pending/unknown không tự paid; lỗi xuất sau thanh toán ngoài hệ thống đưa vào reconcile có nghĩa vụ hoàn trả/giao hợp lệ. Test retry, tiền thiếu, no-stock, late success.

## 5. Entity và phụ thuộc

Order/Fulfillment, Payment/Allocation (Finance), Inventory movement/cost, Accounting/Invoice evidence, Document.

Tham chiếu [06 · Modular Order](../06%20%C2%B7%20Modular%20Order%20433185022afc81598482dfe0280b4dfa.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

checkoutImmediate / confirmCashAndFulfill / resolvePaymentOutcome. Contract logic, method/route/permission code cần đối chiếu source. Xác minh actor, scope, quyền, Capability/readiness trước thao tác, không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | orderRef/version, method, actual cash evidence hoặc verified payment ref, key |
| Output | order/fulfillment/payment statuses, movement/payment refs, receipt/invoice ref nếu có, reconciliation blockers |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Order điều phối các API nội bộ, Finance sở hữu provider; dùng idempotency/locking và durable evidence; tách external side effect khỏi transaction.

## 9. Ngoại lệ và kiểm thử

PAYMENT_UNVERIFIED; AMOUNT_MISMATCH; STOCK_UNAVAILABLE; RECONCILIATION_REQUIRED. Test retry, tiền thiếu, cash rollback, paid-but-no-stock, late success.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.