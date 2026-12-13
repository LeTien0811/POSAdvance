# IVT-06 — Đối soát, closing và báo cáo

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác nhận route/schema/implementation hoặc tuân thủ pháp luật.

</aside>

## 1. Mục đích nghiệp vụ

Đối soát, closing và báo cáo. Phạm vi Store/chủ thể/kỳ hợp lệ, quyền đọc cost nếu xem giá trị.

**Tác nhân:** Actor có quyền đối soát tồn/giá vốn; Accounting consumer khi closing.

## 2. Ví dụ thực tế

Cuối kỳ, tồn đầu 100 + nhập 40 − xuất 30 = 110 chai; nếu sổ khác lot thực tế, báo chênh chứ không sửa ngầm.

## 3. Luồng hoạt động

1. Xác minh scope/time và policy; lấy opening, posted movement, reservation/lot và balance theo mốc nhất quán.
2. Đối chiếu lượng/giá trị đầu + phát sinh ± adjustment = cuối; hiển thị chênh và chứng cứ nguồn.
3. Nếu valuation cuối kỳ áp dụng, xác định dữ liệu đủ và tạo evidence final/adjustment hợp lệ qua luồng được duyệt.
4. Gửi kết quả completeness/blockers cho Accounting closing; recheck trước khóa, không tự mở kỳ.
5. Tra cứu/export theo quyền, giữ historical snapshot; correction đi qua STK-05/ACC-07.

## 4. Business Rules

INV-BR-03/05/06/08; ACC-BR-06/07. Không fake final, không sửa balance tự động.

Yêu cầu gốc được bảo toàn: Actor có quyền xem theo scope/time; reconcile balance với movement/lot, số lượng và giá trị; báo lỗi chênh không tự sửa; cuối kỳ final valuation khi áp dụng, tạo adjustment có căn cứ; khóa theo Accounting. Test opening + delta, kỳ khóa, lịch sử không đổi.

## 5. Entity và phụ thuộc

Balance, Movement, Lot, Reservation, ValuationPolicy/evidence, AccountingPeriod.

Tham chiếu [05 · Modular Inventory](../05%20%C2%B7%20Modular%20Inventory%20433185022afc81e1b71edbf782a52b1f.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

reconcileInventory / finalizeValuation / getInventoryReport. Contract logic, method/route/permission code cần đối chiếu source. Xác minh actor, scope, quyền, Capability/readiness trước thao tác, không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | store/period/filter, valuation policy ref, confirmation nếu finalize |
| Output | opening/movement/closing totals, discrepancies, valuation evidence, blockers |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Inventory reporting đọc projection có scope; finalization command khóa/recheck kỳ và nguồn; Accounting sở hữu khóa kỳ.

## 9. Ngoại lệ và kiểm thử

RECONCILIATION_MISMATCH; INCOMPLETE_VALUATION; PERIOD_LOCKED. Test công thức tồn, giá trị cân, pending movement, kỳ khóa và quyền cost.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.