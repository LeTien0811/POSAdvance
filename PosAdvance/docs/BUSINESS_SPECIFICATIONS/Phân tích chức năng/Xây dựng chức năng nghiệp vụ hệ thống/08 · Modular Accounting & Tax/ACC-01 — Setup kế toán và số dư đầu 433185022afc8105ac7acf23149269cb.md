# ACC-01 — Setup kế toán và số dư đầu

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic; pháp lý cần kiểm chứng điều khoản trước kích hoạt production, không xác nhận source hoặc compliance.

</aside>

## 1. Mục đích nghiệp vụ

Setup kế toán và số dư đầu. Chủ thể và chế độ xác định, rule pháp lý verified, dữ liệu opening hợp lệ.

**Tác nhân:** Group/Merchant actor có quyền setup kế toán, người duyệt nếu áp dụng.

## 2. Ví dụ thực tế

Doanh nghiệp mở sổ với số dư đầu có chứng cứ thay vì suy từ các đơn POS cũ.

## 3. Luồng hoạt động

1. Hướng dẫn chế độ, kỳ, COA, mẫu biểu, quy tắc valuation và hồ sơ bắt buộc.
2. Xác nhận taxpayer/accounting scope, method, currency, period, mappings theo chế độ.
3. Nhập opening balance/evidence, kiểm tra cân bằng và đối soát nguồn kho/công nợ.
4. Duyệt/xác nhận posting opening theo quyền, idempotent; chỉ READY khi đầy đủ.
5. Giữ lịch sử ngoài phạm vi, không backfill giả.

## 4. Business Rules

ACC-BR-01/02/08; không mặc định Group là chủ thể.

Yêu cầu gốc được bảo toàn: Actor có quyền xác nhận hồ sơ/chế độ/COA/period/mapping/valuation, hướng dẫn biểu mẫu và nguồn pháp lý; nhập opening có chứng cứ, đối chiếu cân bằng và xác nhận; readiness chỉ sau thành công. Test thiếu mapping, opening lệch, không suy lịch sử.

## 5. Entity và phụ thuộc

AccountingProfile, COA, AccountMapping, Period, Journal opening, Inventory/Finance evidence.

Tham chiếu [08 · Modular Accounting & Tax](../08%20%C2%B7%20Modular%20Accounting%20&%20Tax%20433185022afc81e5be1bdd4b9e58e547.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

setupAccounting / validateOpening / postOpeningJournal. Contract logic, method/route/permission code cần đối chiếu source. Backend xác minh actor hoặc consumer, scope, quyền, Capability/readiness; không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | profile, regime/period/method, mappings, opening lines/evidence, key |
| Output | profile/readiness, opening journal ref, blockers |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Accounting sở hữu setup/journal, kiểm tra scope, balance, kỳ; Group chỉ xác nhận Capability.

## 9. Ngoại lệ và kiểm thử

MAPPING_MISSING; OPENING_UNBALANCED; LEGAL_RULE_UNVERIFIED; test retry, thiếu chứng cứ.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.