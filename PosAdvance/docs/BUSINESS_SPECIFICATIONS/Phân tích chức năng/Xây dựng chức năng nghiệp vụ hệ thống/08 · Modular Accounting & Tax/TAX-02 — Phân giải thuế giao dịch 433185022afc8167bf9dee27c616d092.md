# TAX-02 — Phân giải thuế giao dịch

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic; pháp lý cần kiểm chứng điều khoản trước kích hoạt production, không xác nhận source hoặc compliance.

</aside>

## 1. Mục đích nghiệp vụ

Phân giải thuế giao dịch. Taxpayer/method và lựa chọn Product hợp lệ, rule pháp lý verified nếu bắt buộc.

**Tác nhân:** Order/Invoice consumer hoặc actor có quyền quote.

## 2. Ví dụ thực tế

Ví dụ minh họa nếu giao dịch hợp lệ chịu 8%, net 100.000đ, thuế 8.000đ, gross 108.000đ; không khẳng định hàng nào được hưởng mức này.

## 3. Luồng hoạt động

1. Nhận context chủ thể, ngày nghiệp vụ, selection, netPrice, unit/qty/discount.
2. Resolve treatment/rule hiệu lực và applicability; không đoán từ Category hoặc áp khấu trừ đại trà.
3. Tính taxable base/tax/total theo phương pháp áp dụng bằng decimal; phân bổ rounding residual nhất quán.
4. Trả rule version, classification, effective date, amount snapshot; nếu thiếu rule bắt buộc chặn.
5. Order xác nhận lưu evidence; Invoice/Accounting dùng cùng nguồn, không tính lại master.

## 4. Business Rules

TAX-BR-01–03; giá trước VAT theo TL-03. Công thức chỉ áp dụng đúng phương pháp.

Yêu cầu gốc được bảo toàn: Nhận chủ thể/phương pháp, Product tax selection, ngày nghiệp vụ, giá trước VAT, discount, unit/qty; kiểm tra rule hiệu lực và applicability, tính backend, trả snapshot và total; thiếu rule bắt buộc chặn. Test minh họa 100.000+8.000, mixed rates, rounding, không áp công thức khấu trừ cho mọi chủ thể.

## 5. Entity và phụ thuộc

TaxpayerProfile, TaxRule, Product selection, Pricing/Promotion quote, Order snapshot.

Tham chiếu [08 · Modular Accounting & Tax](../08%20%C2%B7%20Modular%20Accounting%20&%20Tax%20433185022afc81e5be1bdd4b9e58e547.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

resolveTransactionTax. Contract logic, method/route/permission code cần đối chiếu source. Backend xác minh actor hoặc consumer, scope, quyền, Capability/readiness; không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | taxpayer/method, product selection, date, qty/unit, net/discount, verified context |
| Output | classification, rule revision, taxable base, tax amount/rate, total, blockers |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Tax resolver authoritative; không ghi Order/Invoice; sử dụng BigDecimal, version rule và evidence.

## 9. Ngoại lệ và kiểm thử

TAX_RULE_INVALID; TAX_PROFILE_INCOMPLETE; test mixed rates, rounding, method trực tiếp khác khấu trừ.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.