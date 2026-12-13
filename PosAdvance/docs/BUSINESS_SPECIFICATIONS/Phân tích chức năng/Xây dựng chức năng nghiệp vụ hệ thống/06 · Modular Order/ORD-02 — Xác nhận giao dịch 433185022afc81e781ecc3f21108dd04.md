# ORD-02 — Xác nhận giao dịch

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác nhận route/schema/implementation hoặc tuân thủ pháp luật.

</aside>

## 1. Mục đích nghiệp vụ

Xác nhận giao dịch. Draft còn hiệu lực, quote/version hợp lệ, quyền và dữ liệu bắt buộc đủ.

**Tác nhân:** POS/Order actor có quyền xác nhận đơn.

## 2. Ví dụ thực tế

Giá thay đổi giữa lúc lập giỏ và bấm xác nhận: backend trả báo giá mới, không âm thầm thu giá khác.

## 3. Luồng hoạt động

1. Khóa/revalidate draft, identity, scope, Product/Category, unit, giá/VAT và yêu cầu Capability hiện hành.
2. Tính lại quote và promotion; nếu khác giá đã đồng ý, trả thay đổi để xác nhận lại.
3. Khi hợp lệ, lưu snapshot đầy đủ line/category/unit/price/discount/tax và bằng chứng yêu cầu giao dịch.
4. Với giao sau cần reserve tracked, gọi Inventory theo nguồn; ghi claim promotion đúng policy, không duplicate.
5. Commit trạng thái xác nhận và nghĩa vụ; rollback nếu bước bắt buộc nội bộ lỗi; trả refs/version.

## 4. Business Rules

ORD-BR-02/03/04/06/09/10. Xác nhận không đồng nghĩa thu tiền/giao hàng/issued.

Yêu cầu gốc được bảo toàn: Revalidate quote, Product, scope, VAT, config/readiness, điều kiện ưu đãi; snapshot giá/thuế/đơn vị/Category, xác nhận nghĩa vụ; nếu giao sau reserve tracked theo policy, giữ source; lỗi rollback. Quote thay đổi yêu cầu xác nhận lại. Test concurrent confirm, thiếu tồn, giá hết hiệu lực.

## 5. Entity và phụ thuộc

Order/Line snapshot, Pricing, Promotion usage, Tax evidence, Reservation, Group configuration.

Tham chiếu [06 · Modular Order](../06%20%C2%B7%20Modular%20Order%20433185022afc81598482dfe0280b4dfa.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

confirmOrder. Contract logic, method/route/permission code cần đối chiếu source. Xác minh actor, scope, quyền, Capability/readiness trước thao tác, không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | cartRef, expectedVersion, acceptedQuoteRevision, fulfillment option, confirmation/key |
| Output | confirmed orderRef/version, obligations, totals/snapshots, reservation refs hoặc updated quote |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Order command lock/revalidate; API module tham gia cùng transaction nếu cần; key/source unique; không commit dở dang.

## 9. Ngoại lệ và kiểm thử

QUOTE_CHANGED; INSUFFICIENT_STOCK; SETUP_INCOMPLETE; IDEMPOTENCY_CONFLICT. Test confirm đồng thời, giá hết hiệu lực, thiếu tồn, rollback claim.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.