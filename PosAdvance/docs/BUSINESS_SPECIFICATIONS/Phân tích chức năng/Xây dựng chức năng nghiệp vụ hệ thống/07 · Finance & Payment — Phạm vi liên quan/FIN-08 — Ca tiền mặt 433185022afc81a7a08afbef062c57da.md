# FIN-08 — Ca tiền mặt

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic; pháp lý cần kiểm chứng điều khoản trước kích hoạt production, không xác nhận source hoặc compliance.

</aside>

## 1. Mục đích nghiệp vụ

Ca tiền mặt. Cash shift được bật, quỹ và actor hợp lệ.

**Tác nhân:** Thu ngân/manager có quyền quản lý ca tiền mặt.

## 2. Ví dụ thực tế

Đầu ca 100.000đ, thu thêm 500.000đ, cuối ca đếm 590.000đ; chênh 10.000đ cần giải trình.

## 3. Luồng hoạt động

1. Mở ca, kiểm tra ca chồng lấn và opening evidence.
2. Tập hợp movement nguồn theo ca, không ghi lại payment.
3. Cuối ca kiểm đếm thực tế, tính expected và discrepancy.
4. Giải trình/duyệt theo policy, recheck movement concurrent trước close.
5. Lưu kết quả/audit, không sửa giao dịch nguồn.

## 4. Business Rules

FIN-BR-07/08; không bắt ca cho mọi mô hình.

Yêu cầu gốc được bảo toàn: Mở ca theo scope, ghi opening, tập hợp movement nguồn; cuối ca kiểm đếm, đối soát chênh lệch và xác nhận; close không sửa giao dịch. Test ca chồng lấn, thu ngoài ca theo policy, chênh lệch.

## 5. Entity và phụ thuộc

CashShift, CashRegister, CashMovement, discrepancy evidence.

Tham chiếu [07 · Finance & Payment — Phạm vi liên quan](../07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan%20433185022afc8140a5c2fa31428d5310.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

openShift / reconcileShift / closeShift. Contract logic, method/route/permission code cần đối chiếu source. Backend xác minh actor hoặc consumer, scope, quyền, Capability/readiness; không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | register, opening/count evidence, reason, version/key |
| Output | shift status, expected/actual/discrepancy, audit |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Finance lock register/shift theo scope, close không overwrite movement.

## 9. Ngoại lệ và kiểm thử

SHIFT_CONFLICT; COUNT_MISMATCH; APPROVAL_REQUIRED; test ca chồng, thu concurrent, chênh lệch.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.