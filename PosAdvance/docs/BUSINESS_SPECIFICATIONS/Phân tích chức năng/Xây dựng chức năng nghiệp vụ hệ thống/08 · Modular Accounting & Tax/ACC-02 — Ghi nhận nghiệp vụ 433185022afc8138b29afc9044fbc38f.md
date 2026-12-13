# ACC-02 — Ghi nhận nghiệp vụ

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic; pháp lý cần kiểm chứng điều khoản trước kích hoạt production, không xác nhận source hoặc compliance.

</aside>

## 1. Mục đích nghiệp vụ

Ghi nhận nghiệp vụ. Source evidence, mapping và kỳ hợp lệ, recognition rule xác minh.

**Tác nhân:** Consumer từ nguồn nghiệp vụ xác nhận hoặc kế toán có quyền.

## 2. Ví dụ thực tế

Giao hàng hợp lệ tạo evidence doanh thu theo recognition rule; thu tiền sau là settlement riêng.

## 3. Luồng hoạt động

1. Xác minh source/line/purpose, scope, idempotency và mốc ghi nhận.
2. Resolve COA mapping, tax/amount/currency theo evidence; không dùng master hiện tại tùy ý.
3. Tạo Journal draft logic, kiểm tra tổng Nợ=Có, kỳ và approval nếu cần.
4. Lock/recheck và post Journal bất biến, liên kết source; nếu lỗi giữ obligation, không fake posted.
5. Trả journal refs/status, đối chiếu duplicate và audit.

## 4. Business Rules

ACC-BR-02/03/06; không coi payment/invoice luôn là revenue.

Yêu cầu gốc được bảo toàn: Nhận evidence đã xác nhận từ module nguồn, resolve recognition/mapping/period, validate scope và balance, tạo Journal idempotent; lỗi không fake posted, giữ obligation/retry phù hợp. Test duplicate source, journal lệch, period locked, mapping thiếu, payment không tự là revenue.

## 5. Entity và phụ thuộc

JournalEntry/Line, AccountMapping, Period, source evidence.

Tham chiếu [08 · Modular Accounting & Tax](../08%20%C2%B7%20Modular%20Accounting%20&%20Tax%20433185022afc81e5be1bdd4b9e58e547.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

postBusinessJournal. Contract logic, method/route/permission code cần đối chiếu source. Backend xác minh actor hoặc consumer, scope, quyền, Capability/readiness; không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | sourceRef, postingPurpose, evidence, effective time, currency, key |
| Output | journal ref, status, balanced totals, blockers |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Accounting service kiểm tra unique source/purpose, lock period; module nguồn không ghi journal repo.

## 9. Ngoại lệ và kiểm thử

MAPPING_MISSING; UNBALANCED_JOURNAL; PERIOD_LOCKED; test duplicate, kỳ khóa, payment không tự revenue.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.