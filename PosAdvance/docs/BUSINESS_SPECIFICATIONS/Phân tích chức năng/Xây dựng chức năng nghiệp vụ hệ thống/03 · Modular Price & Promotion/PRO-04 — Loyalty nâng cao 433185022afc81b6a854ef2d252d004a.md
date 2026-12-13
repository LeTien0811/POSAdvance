# PRO-04 — Loyalty nâng cao

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác nhận route/schema/implementation hoặc tuân thủ pháp luật.

</aside>

## 1. Mục đích nghiệp vụ

Loyalty nâng cao. Loyalty đã setup ledger/đối soát và quy tắc kế toán, không bắt POS cơ bản dùng.

**Tác nhân:** Actor có quyền loyalty, Order/Finance consumer.

## 2. Ví dụ thực tế

Khách đổi điểm khi mua hàng rồi trả một phần; hệ thống đảo đúng điểm theo giao dịch gốc.

## 3. Luồng hoạt động

1. Xác minh customer, scope, rule version và giao dịch đủ điều kiện.
2. Ghi tích điểm bằng ledger theo source; đổi điểm kiểm tra số dư/hạn và khóa khi commit.
3. Hủy/return tham chiếu source, bù điểm theo policy và lượng còn được bù.
4. Xử lý hết hạn idempotent, đối soát ledger và chuyển evidence cho Accounting; không tự coi là doanh thu.

## 4. Business Rules

PRO-BR-01/03/04/05; không âm số dư; không áp tỷ lệ điểm như fair value mặc định.

Yêu cầu gốc được bảo toàn: Chỉ hiệu lực khi setup; ghi ledger tích/đổi/hết hạn idempotent theo giao dịch đủ điều kiện; hoàn trả đảo điểm theo chứng cứ; không số dư âm hoặc ghi doanh thu tùy ý. Accounting xác định nghĩa vụ phân bổ theo chế độ áp dụng. Test retry, đổi điểm đồng thời, hoàn trả, hết hạn.

## 5. Entity và phụ thuộc

Loyalty ledger/balance, promotion rule, Order source, Accounting evidence.

Tham chiếu [03 · Modular Price & Promotion](../03%20%C2%B7%20Modular%20Price%20&%20Promotion%20433185022afc81e1b036dfc45bcaafd2.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

earn / redeem / reverse / expireLoyaltyPoints. Contract logic, method/route/permission code cần đối chiếu source. Xác minh actor, scope, quyền, Capability/readiness trước thao tác, không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | customerRef, ruleRevision, source, points/evidence, idempotency key |
| Output | ledgerRef, balance, claim/evidence, status |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Loyalty service reuse source nếu có, transaction lock balance/ledger; Accounting sở hữu recognition; không sửa entry lịch sử.

## 9. Ngoại lệ và kiểm thử

INSUFFICIENT_POINTS; EXPIRED_POINTS; DUPLICATE_SOURCE; test concurrent redeem, replay, partial return, expiry.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.