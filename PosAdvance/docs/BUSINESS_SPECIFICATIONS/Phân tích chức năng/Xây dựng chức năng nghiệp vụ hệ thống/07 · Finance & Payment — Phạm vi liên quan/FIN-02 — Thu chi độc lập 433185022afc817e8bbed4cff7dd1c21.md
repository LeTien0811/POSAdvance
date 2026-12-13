# FIN-02 — Thu chi độc lập

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic; pháp lý cần kiểm chứng điều khoản trước kích hoạt production, không xác nhận source hoặc compliance.

</aside>

## 1. Mục đích nghiệp vụ

Thu chi độc lập. Quỹ hợp lệ, tiền thực tế và chứng cứ, kỳ cho phép.

**Tác nhân:** Actor có quyền thu/chi trong scope.

## 2. Ví dụ thực tế

Chủ tiệm ghi thu 200.000đ và chi điện 50.000đ; không cần lập Order giả.

## 3. Luồng hoạt động

1. Chọn thu/chi, quỹ, loại nguồn, amount/currency và thời điểm.
2. Kiểm tra quyền, scope, kỳ, evidence và source duplicate.
3. Xác nhận tiền thực tế, ghi movement idempotent, audit.
4. Trả số dư/phiếu theo quyền; Accounting nhận evidence nếu áp dụng.

## 4. Business Rules

FIN-BR-02/08/09; không coi mọi thu là doanh thu hoặc chi là chi phí.

Yêu cầu gốc được bảo toàn: Nhập loại thu/chi, tiền, thời điểm, nguồn/chứng cứ; kiểm tra quyền, kỳ và tiền thực tế; post movement idempotent; trả phiếu mẫu/chứng từ khi áp dụng. Test không cần Product/Order, chuyển tiền không phải doanh thu.

## 5. Entity và phụ thuộc

CashMovement, Receipt/Expense, MoneyAccount, Document, Accounting.

Tham chiếu [07 · Finance & Payment — Phạm vi liên quan](../07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan%20433185022afc8140a5c2fa31428d5310.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

recordReceipt / recordExpense. Contract logic, method/route/permission code cần đối chiếu source. Backend xác minh actor hoặc consumer, scope, quyền, Capability/readiness; không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | account, direction, amount, category/source, occurredAt, evidence, key |
| Output | movement ref, status, balance projection, document ref |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Finance lock quỹ khi cần, kiểm tra source unique; không ghi Order giả.

## 9. Ngoại lệ và kiểm thử

INVALID_AMOUNT; PERIOD_LOCKED; DUPLICATE_SOURCE; test không Order, retry, quyền khác Store.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.