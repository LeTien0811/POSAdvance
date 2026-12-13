# TAX-01 — Quản trị danh mục thuế

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic; pháp lý cần kiểm chứng điều khoản trước kích hoạt production, không xác nhận source hoặc compliance.

</aside>

## 1. Mục đích nghiệp vụ

Quản trị danh mục thuế. Có văn bản chính thức đã kiểm chứng điều khoản, đối tượng và hiệu lực trước publish.

**Tác nhân:** System actor có quyền quản trị thuế.

## 2. Ví dụ thực tế

Quản trị danh mục thuế có hiệu lực từ ngày quy định; Product chỉ chọn mục hợp lệ, không tự nhập rate.

## 3. Luồng hoạt động

1. Ghi classification, rate/treatment, rule version, căn cứ, phạm vi và interval.
2. Phân biệt 0%, không chịu thuế, không phải kê khai/nộp và phương pháp trực tiếp; kiểm tra overlap.
3. Review chứng cứ, xác nhận publish theo quyền; thiếu căn cứ giữ draft.
4. Product đọc danh mục hiệu lực, người dùng chọn; revision đã dùng giữ bất biến.

## 4. Business Rules

TAX-BR-01/03; PRD-BR-08; không hardcode danh sách thuế từ tư liệu chưa kiểm chứng.

Yêu cầu gốc được bảo toàn: System actor được phép; ghi căn cứ chính thức, đối tượng, hiệu lực, phân loại/rate và revision; kiểm tra overlap, audit, xác nhận; không sửa rule đã dùng. Product chọn danh mục hiệu lực, không nhập tỷ lệ tùy ý. Test rate 0 khác KCT, hết hiệu lực, rule tương lai, source chưa xác minh không publish.

## 5. Entity và phụ thuộc

TaxRule, TaxClassification, Policy, source legal evidence, Product.

Tham chiếu [08 · Modular Accounting & Tax](../08%20%C2%B7%20Modular%20Accounting%20&%20Tax%20433185022afc81e5be1bdd4b9e58e547.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

createTaxRuleRevision / publishTaxRule / listEligibleSelections. Contract logic, method/route/permission code cần đối chiếu source. Backend xác minh actor hoặc consumer, scope, quyền, Capability/readiness; không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | classification, treatment/rate, effective interval, applicability, legal evidence, version |
| Output | rule ref/revision, status, valid selections/blockers |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Tax service quản lý rule version và overlap; quyền System; không sửa snapshot giao dịch.

## 9. Ngoại lệ và kiểm thử

LEGAL_RULE_UNVERIFIED; RULE_OVERLAP; INVALID_TREATMENT; test 0 khác KCT, rule tương lai/hết hiệu lực.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.