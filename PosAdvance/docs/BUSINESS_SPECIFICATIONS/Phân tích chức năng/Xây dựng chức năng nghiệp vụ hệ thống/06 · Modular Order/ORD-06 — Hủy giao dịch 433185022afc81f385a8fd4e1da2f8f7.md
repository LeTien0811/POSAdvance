# ORD-06 — Hủy giao dịch

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác nhận route/schema/implementation hoặc tuân thủ pháp luật.

</aside>

## 1. Mục đích nghiệp vụ

Hủy giao dịch. Order đúng phạm vi/version; lý do hủy, điều kiện nguồn và payment evidence hợp lệ.

**Tác nhân:** Actor có quyền hủy Order theo trạng thái và scope.

## 2. Ví dụ thực tế

Đơn đặt chưa giao bị hủy; nếu đã thu tiền qua ngân hàng chưa rõ kết quả, phải đối soát trước xử lý tiền.

## 3. Luồng hoạt động

1. Đọc trạng thái Order/fulfillment/payment/reservation, xác minh quyền và lý do.
2. Draft hủy không tạo tiền/tồn; confirmed chưa giao xác định phần còn có thể hủy.
3. Kiểm tra payment đã thu/pending/unknown, chuyển Finance xử lý nghĩa vụ refund/reconcile; không coi timeout là failed.
4. Release phần reservation chưa xuất và compensate promotion hợp lệ, recheck concurrency; giữ phần đã giao.
5. Nếu đã giao, dùng ORD-07 thay vì xóa; audit và trả trạng thái cùng nghĩa vụ còn mở.

## 4. Business Rules

ORD-BR-05/06/08/10; INV-BR-07. Không release đã xuất, không auto resurrect khi callback đến muộn.

Yêu cầu gốc được bảo toàn: Draft hủy không tạo movement/payment; confirmed chưa giao release phần hợp lệ, xử lý payment đã thu/unknown qua Finance; đã giao không xóa, chuyển return. Recheck source, quyền, phiên bản. Test hủy đồng thời payment callback, không release đã xuất.

## 5. Entity và phụ thuộc

Order/Line, Reservation, Promotion usage, Payment/Refund, fulfillment evidence.

Tham chiếu [06 · Modular Order](../06%20%C2%B7%20Modular%20Order%20433185022afc81598482dfe0280b4dfa.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

cancelDraft / cancelConfirmedRemainder. Contract logic, method/route/permission code cần đối chiếu source. Xác minh actor, scope, quyền, Capability/readiness trước thao tác, không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | orderRef, lines/qty nếu hủy phần, reason, expectedVersion, key |
| Output | cancel status, released qty, remaining fulfillment, refund/reconcile refs |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Order lock transition và source remaining; gọi Inventory/Promotion bù nội bộ; Finance quản lý external refund; không ghi chéo.

## 9. Ngoại lệ và kiểm thử

INVALID_TRANSITION; ALREADY_FULFILLED; PAYMENT_UNRESOLVED. Test hủy tranh callback, không release committed, draft không movement, retry.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.