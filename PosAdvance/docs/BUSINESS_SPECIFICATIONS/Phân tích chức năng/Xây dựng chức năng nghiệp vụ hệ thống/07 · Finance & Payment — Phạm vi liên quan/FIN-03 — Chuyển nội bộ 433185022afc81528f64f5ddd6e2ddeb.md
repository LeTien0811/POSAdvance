# FIN-03 — Chuyển nội bộ

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic; pháp lý cần kiểm chứng điều khoản trước kích hoạt production, không xác nhận source hoặc compliance.

</aside>

## 1. Mục đích nghiệp vụ

Chuyển nội bộ. Hai tài khoản hợp lệ, quyền chuyển và nguồn tiền đủ.

**Tác nhân:** Actor được quyền chuyển tiền giữa hai tài khoản.

## 2. Ví dụ thực tế

Chuyển 1 triệu từ két sang ngân hàng; báo cáo hợp nhất không tăng doanh thu.

## 3. Luồng hoạt động

1. Xác minh nguồn/đích, currency và amount; xác định nội bộ hay external.
2. Tạo transfer ref duy nhất; ghi hai vế nguyên tử nếu cùng DB và thực nhận.
3. Nếu external, giữ pending/unknown và đối soát xác nhận từng chặng, không giả vế nhận.
4. Khi xác nhận, liên kết movement, đối chiếu và audit.

## 4. Business Rules

FIN-BR-02/08/09; transfer không phải thu/chi kinh doanh.

Yêu cầu gốc được bảo toàn: Xác minh hai tài khoản cùng phạm vi hợp lệ, số tiền và source, ghi hai vế liên kết; nếu qua bank giữ trạng thái chuyển đang xử lý; không tạo thu/chi kinh doanh giả. Test một vế lỗi rollback hoặc reconcile, retry không trùng.

## 5. Entity và phụ thuộc

MoneyAccount, Transfer evidence, CashMovement, provider reconciliation.

Tham chiếu [07 · Finance & Payment — Phạm vi liên quan](../07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan%20433185022afc8140a5c2fa31428d5310.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

transferMoney / confirmTransfer. Contract logic, method/route/permission code cần đối chiếu source. Backend xác minh actor hoặc consumer, scope, quyền, Capability/readiness; không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | source/destination refs, amount, currency, evidence/key |
| Output | transfer ref, linked movements, status, blockers |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Finance kiểm soát lock order và idempotency; external reconcile riêng.

## 9. Ngoại lệ và kiểm thử

INSUFFICIENT_FUNDS; TRANSFER_UNRESOLVED; test lỗi một vế, duplicate, không tăng doanh thu.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.