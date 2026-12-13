# ACC-03 — Giá vốn và tài sản

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic; pháp lý cần kiểm chứng điều khoản trước kích hoạt production, không xác nhận source hoặc compliance.

</aside>

## 1. Mục đích nghiệp vụ

Giá vốn và tài sản. Valuation/cost evidence hợp lệ, purpose và mapping theo chế độ.

**Tác nhân:** Kế toán hoặc Inventory/Stock consumer có chứng cứ giá vốn/tài sản.

## 2. Ví dụ thực tế

Hàng hóa chuyển sang nguyên vật liệu có phiếu, không sửa loại Product cũ để đổi toàn bộ lịch sử.

## 3. Luồng hoạt động

1. Xác minh source movement, qty/value, purpose và valuation state.
2. Resolve account mapping theo chế độ/purpose, không suy từ Category.
3. Post giá vốn/chuyển loại theo ACC-02; giữ source cost và references.
4. Nếu cuối kỳ cần final adjustment, đối chiếu provisional/final evidence và tạo correction hợp lệ.
5. Return tham chiếu cost gốc; không tính lại bằng giá hiện tại.

## 4. Business Rules

ACC-BR-02–04/06; INV-BR-05/06.

Yêu cầu gốc được bảo toàn: Nhận Inventory cost evidence, stock purpose và valuation policy; xác định mapping hợp lệ, post cost/chuyển loại, provisional/final adjustment nếu áp dụng; giữ cost source. Test return dùng cost gốc, chuyển hàng sang NVL, không backfill fake.

## 5. Entity và phụ thuộc

Inventory cost evidence, Stock conversion, AccountMapping, Journal.

Tham chiếu [08 · Modular Accounting & Tax](../08%20%C2%B7%20Modular%20Accounting%20&%20Tax%20433185022afc81e5be1bdd4b9e58e547.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

postCostJournal / postAssetConversion / finalizeCostAdjustment. Contract logic, method/route/permission code cần đối chiếu source. Backend xác minh actor hoặc consumer, scope, quyền, Capability/readiness; không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | movement/cost refs, purpose, valuation evidence, period/key |
| Output | journal refs, cost/value evidence, adjustment status |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Accounting ghi Journal; Inventory sở hữu cost; thiếu mapping chặn, không tạo tài khoản giả.

## 9. Ngoại lệ và kiểm thử

COST_EVIDENCE_MISSING; INVALID_PURPOSE; PERIOD_LOCKED; test return cost gốc, chuyển loại, replay.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.