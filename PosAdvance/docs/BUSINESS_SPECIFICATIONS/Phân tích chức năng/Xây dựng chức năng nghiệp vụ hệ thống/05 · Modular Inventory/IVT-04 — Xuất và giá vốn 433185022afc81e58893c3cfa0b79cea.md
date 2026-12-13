# IVT-04 — Xuất và giá vốn

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác nhận route/schema/implementation hoặc tuân thủ pháp luật.

</aside>

## 1. Mục đích nghiệp vụ

Xuất và giá vốn. Tracking áp dụng, tồn khả dụng hoặc reservation hợp lệ, kỳ mở và source chưa xuất đủ.

**Tác nhân:** Stock/Order consumer đã authorized, nguồn fulfillment hợp lệ.

## 2. Ví dụ thực tế

Xuất 5 chai từ hai lô; thứ tự xuất vật lý FEFO không mặc nhiên là FIFO giá vốn.

## 3. Luồng hoạt động

1. Xác minh source/line, lượng cơ sở, scope, reservation và idempotency; khóa balance/lot.
2. Recheck available, lot đủ điều kiện/hạn, lượng đã xuất theo source; không dùng reservation của đơn khác.
3. Chọn allocation vật lý theo policy; resolve valuation độc lập, ghi cost evidence từng phần.
4. Ghi issue movement và cập nhật balance/lot/reserved/value nhất quán; commit đúng phần reservation.
5. Trả movement, allocation, cost refs; source cập nhật fulfillment/voucher trong transaction nội bộ, lỗi rollback.

## 4. Business Rules

INV-BR-02–08; STK-BR-04; ORD-BR-05/06. Không xuất âm mặc định, không bỏ bước cost do lỗi.

Yêu cầu gốc được bảo toàn: Nhận source hợp lệ, validate reservation hoặc direct issue; allocate vật lý và valuation độc lập theo policy, decrement đúng lượng, lưu lot/cost evidence, commit nguyên tử với nghiệp vụ nội bộ. Test thiếu tồn, allocation nhiều lot, lặp request, lỗi giữa movement/balance.

## 5. Entity và phụ thuộc

Balance, Lot, Movement, Reservation, cost allocation, Stock/Order source.

Tham chiếu [05 · Modular Inventory](../05%20%C2%B7%20Modular%20Inventory%20433185022afc81e1b71edbf782a52b1f.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

commitIssue / issueDirect. Contract logic, method/route/permission code cần đối chiếu source. Xác minh actor, scope, quyền, Capability/readiness trước thao tác, không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | source/line, verified store/product, baseQty, reservation/lot refs, valuation/period, key |
| Output | movementRefs, lot allocation, baseQty, cost evidence, remaining reservation |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Inventory command kiểm soát lock, source remaining và cost; tránh vòng dependency Order; không provider network dưới lock.

## 9. Ngoại lệ và kiểm thử

INSUFFICIENT_STOCK; INVALID_RESERVATION; LOT_UNAVAILABLE; PERIOD_LOCKED. Test allocation nhiều lot, duplicate issue, lỗi giữa balance/movement, tranh tồn.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.