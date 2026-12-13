# PRO-01 — Tạo và xác nhận chương trình

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác nhận route/schema/implementation hoặc tuân thủ pháp luật.

</aside>

## 1. Mục đích nghiệp vụ

Tạo và xác nhận chương trình. Promotion Capability READY; rule pháp lý tương ứng đã được xác minh trước publish.

**Tác nhân:** Group/Merchant actor có quyền quản trị khuyến mại.

## 2. Ví dụ thực tế

Tạo chương trình mua hai chai tặng một; chưa chạy khi hồ sơ/điều kiện bắt buộc chưa xác minh.

## 3. Luồng hoạt động

1. Nhập loại chương trình, điều kiện, lợi ích, hiệu lực, scope, limit/budget nếu áp dụng.
2. Validate Product/quà tặng, ưu tiên, stacking, số lượng và căn cứ pháp lý theo hình thức.
3. Nếu thiếu chứng cứ giữ draft và nêu blockers, không bypass; xác nhận revision khi đủ điều kiện.
4. Lưu/publish theo lịch, audit; không sửa revision đã sử dụng.

## 4. Business Rules

PRO-BR-01/02/03/05; không hardcode một trần giảm giá cho mọi trường hợp; không engine DSL.

Yêu cầu gốc được bảo toàn: Actor có quyền; chọn loại, điều kiện, ưu đãi, thời gian, scope; kiểm tra trần/ngoại lệ/hồ sơ pháp lý theo rule đã xác minh; thiếu điều kiện giữ draft, không chạy. Audit revision; không cho client tự bypass. Test vượt giới hạn chưa có căn cứ bị chặn.

## 5. Entity và phụ thuộc

Promotion definition/revision, eligibility, benefit, Product, Pricing, Tax/Policy evidence.

Tham chiếu [03 · Modular Price & Promotion](../03%20%C2%B7%20Modular%20Price%20&%20Promotion%20433185022afc81e1b036dfc45bcaafd2.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

createPromotionDraft / validatePromotion / publishPromotion. Contract logic, method/route/permission code cần đối chiếu source. Xác minh actor, scope, quyền, Capability/readiness trước thao tác, không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | type, conditions, benefits, scope, interval, priority, limit, legalEvidence, expectedVersion |
| Output | promotionId/revision, status, blockers, interval |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Promotion service sở hữu rule và usage; validation pháp lý theo rule đã verified, recheck trước publish.

## 9. Ngoại lệ và kiểm thử

LEGAL_RULE_UNVERIFIED; INVALID_BENEFIT; SCOPE_INVALID; OVERLAP; test thiếu căn cứ không publish, gift Product sai nhánh, không sửa revision đã dùng.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.