# FIN-01 — Setup quỹ và tài khoản

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic; pháp lý cần kiểm chứng điều khoản trước kích hoạt production, không xác nhận source hoặc compliance.

</aside>

## 1. Mục đích nghiệp vụ

Setup quỹ và tài khoản. Group chọn chức năng, scope quỹ/tài khoản và chủ thể hợp lệ.

**Tác nhân:** Actor có quyền setup tài chính.

## 2. Ví dụ thực tế

Cửa hàng chỉ ghi thu chi tiền mặt, không cần tạo Product hay kết nối ngân hàng.

## 3. Luồng hoạt động

1. Xác minh actor và Group, xác định nhu cầu tiền mặt/ngân hàng.
2. Nhập quỹ, currency, scope và số dư đầu có chứng cứ nếu cần.
3. Nếu kết nối provider, xác minh kết nối thực tế và hồ sơ; không coi số tài khoản là kết nối.
4. Xác nhận readiness sau kiểm tra và audit; chức năng khác không bị khóa vì setup nâng cao chưa xong.

## 4. Business Rules

FIN-BR-01/09; không giả opening hoặc provider ready.

Yêu cầu gốc được bảo toàn: Actor có quyền cấu hình; xác nhận loại quỹ/tài khoản, scope, currency, opening evidence nếu cần, kết nối provider xác minh; READY khi dữ liệu hợp lệ. Test thiếu kết nối không giả ready, Store không override Capability.

## 5. Entity và phụ thuộc

MoneyAccount, CashRegister, Group readiness, provider evidence.

Tham chiếu [07 · Finance & Payment — Phạm vi liên quan](../07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan%20433185022afc8140a5c2fa31428d5310.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

setupMoneyAccount / verifyBankConnection. Contract logic, method/route/permission code cần đối chiếu source. Backend xác minh actor hoặc consumer, scope, quyền, Capability/readiness; không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | account type/scope/currency, opening evidence, connection reference |
| Output | account ref, readiness, blockers |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Finance sở hữu quỹ và chứng cứ; secret lưu theo cơ chế bảo mật, không log.

## 9. Ngoại lệ và kiểm thử

SETUP_INCOMPLETE; INVALID_SCOPE; test thu chi độc lập, provider chưa kết nối không ready.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.