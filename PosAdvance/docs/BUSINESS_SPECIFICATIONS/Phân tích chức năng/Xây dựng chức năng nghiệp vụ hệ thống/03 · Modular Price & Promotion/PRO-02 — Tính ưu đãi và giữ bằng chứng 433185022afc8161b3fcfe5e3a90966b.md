# PRO-02 — Tính ưu đãi và giữ bằng chứng

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác nhận route/schema/implementation hoặc tuân thủ pháp luật.

</aside>

## 1. Mục đích nghiệp vụ

Tính ưu đãi và giữ bằng chứng. Cart/price snapshot hợp lệ; chương trình hiệu lực và điều kiện đúng scope.

**Tác nhân:** Order consumer thực thi quote/checkout; actor có quyền bán.

## 2. Ví dụ thực tế

Giỏ mua A đủ điều kiện được tặng B; B tracked phải có tồn; hai đơn tranh suất cuối chỉ một được hưởng.

## 3. Luồng hoạt động

1. Nhận cart/quote đã xác minh; resolve eligibility, ưu tiên, stacking và giới hạn.
2. Tính discount/quà tặng, kiểm tra tồn quà nếu tracked; phân bổ giảm giá, giữ tổng và residual xác định, không âm.
3. Trả benefit snapshot để Order xác nhận; quote không tự tiêu thụ limit.
4. Khi checkout, khóa/revalidate claim và điều kiện, ghi usage idempotent cùng nghĩa vụ nội bộ; hủy/return bù theo policy.
5. Chuyển gift/discount evidence cho Inventory, Tax và Accounting qua Order, không giả payment.

## 4. Business Rules

PRO-BR-01–05; ORD-BR-02/03/08; tracked gift không miễn xuất kho.

Yêu cầu gốc được bảo toàn: Nhận cart/quote, xác minh eligibility, ưu tiên, giới hạn và tồn quà khi áp dụng; tính giảm/quà, phân bổ xác định; trả snapshot. Checkout xác nhận usage nguyên tử/chống lặp, hủy/return bù usage theo policy. Test mua A tặng B không bỏ tồn, giảm tổng đúng, không âm, hai checkout tranh suất cuối.

## 5. Entity và phụ thuộc

Promotion revision/usage, Price quote, Order line snapshot, Inventory availability, Tax/Accounting evidence.

Tham chiếu [03 · Modular Price & Promotion](../03%20%C2%B7%20Modular%20Price%20&%20Promotion%20433185022afc81e1b036dfc45bcaafd2.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

quotePromotion / commitPromotionUsage / compensateUsage. Contract logic, method/route/permission code cần đối chiếu source. Xác minh actor, scope, quyền, Capability/readiness trước thao tác, không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | cart source, product/unit/qty, price revision, verified scope/time, idempotency key |
| Output | eligible programs, discount allocations, gift lines, usage ref, snapshot |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Promotion tính/giữ claim; Order điều phối commit; Inventory kiểm tra/trừ tồn theo contract; không dùng quote làm chứng cứ đã commit.

## 9. Ngoại lệ và kiểm thử

LIMIT_EXHAUSTED; GIFT_UNAVAILABLE; PROMOTION_EXPIRED; test 2 checkout tranh suất, giảm không âm, tổng phân bổ đúng, return không double release.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.