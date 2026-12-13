# FIN-05 — Provider và đối soát

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic; pháp lý cần kiểm chứng điều khoản trước kích hoạt production, không xác nhận source hoặc compliance.

</aside>

## 1. Mục đích nghiệp vụ

Provider và đối soát. Provider setup thật, event/reference có bằng chứng và scope.

**Tác nhân:** Provider adapter/worker được xác thực; actor đối soát có quyền.

## 2. Ví dụ thực tế

Webhook ngân hàng đến hai lần hoặc đến sau timeout; chỉ ghi một payment hợp lệ.

## 3. Luồng hoạt động

1. Xác minh signature, event identity, merchant, amount/currency/source.
2. Dedup event; kiểm tra transition hợp lệ, đối chiếu intent hiện hành.
3. Nếu khớp, ghi outcome và allocation đúng một lần; nếu mismatch/unknown giữ hàng chờ.
4. Query provider hoặc manual match theo chứng cứ và thẩm quyền; không charge lại mù.
5. Audit và thông báo nguồn trạng thái xác minh.

## 4. Business Rules

FIN-BR-04/08/09; không coi UNKNOWN là FAILED.

Yêu cầu gốc được bảo toàn: Xác minh signature/provider event, scope/amount/currency, dedup, cập nhật intent hợp lệ; mismatch hoặc timeout UNKNOWN đưa hàng chờ; manual match theo chứng cứ và quyền. Test callback lặp/đến muộn, sai merchant, không charge lại mù.

## 5. Entity và phụ thuộc

Provider event evidence, PaymentIntent/Payment, ReconciliationEvidence.

Tham chiếu [07 · Finance & Payment — Phạm vi liên quan](../07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan%20433185022afc8140a5c2fa31428d5310.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

acceptVerifiedProviderEvent / reconcilePayment. Contract logic, method/route/permission code cần đối chiếu source. Backend xác minh actor hoặc consumer, scope, quyền, Capability/readiness; không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | provider event/ref, signature evidence, amount/currency, verified scope, manual match evidence |
| Output | verified outcome, payment ref, mismatch/blockers |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Adapter xác thực trước xử lý; Finance dedup và transition atomic; không network dưới DB lock.

## 9. Ngoại lệ và kiểm thử

INVALID_SIGNATURE; EVENT_CONFLICT; AMOUNT_MISMATCH; test replay, late success, sai Merchant, timeout.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.