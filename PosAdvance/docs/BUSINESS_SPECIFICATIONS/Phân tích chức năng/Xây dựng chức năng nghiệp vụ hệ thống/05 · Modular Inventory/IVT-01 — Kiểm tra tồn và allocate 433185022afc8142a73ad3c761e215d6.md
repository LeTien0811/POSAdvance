# IVT-01 — Kiểm tra tồn và allocate

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác nhận route/schema/implementation hoặc tuân thủ pháp luật.

</aside>

## 1. Mục đích nghiệp vụ

Kiểm tra tồn và allocate. Workspace hợp lệ, Product/unit đã xác minh, chính sách tracking và readiness tương ứng.

**Tác nhân:** Order/Stock consumer hoặc actor có quyền đọc tồn.

## 2. Ví dụ thực tế

POS cần 5 chai; lô sắp hết hạn còn 3 chai và lô tiếp theo còn 4 chai. Hệ thống đề xuất lấy 3+2, không coi hàng hết hạn là tồn bán được.

## 3. Luồng hoạt động

1. Xác minh Store, Product, scope, mục đích và lượng yêu cầu; quy về đơn vị cơ sở theo factor hợp lệ.
2. Nếu UNTRACKED, trả kết quả không áp dụng tồn, không tạo balance/movement; SERVICE không theo dõi tồn.
3. Đọc onHand, reservation và lot đủ điều kiện; loại hàng hết hạn/hỏng, tính available thực tế.
4. Đề xuất allocation theo FEFO/FIFO vật lý và tie-break xác định; không mặc định đó là thứ tự valuation.
5. Trả kết quả và lý do thiếu; quote không giữ tồn, lệnh reserve/issue phải kiểm tra lại.

## 4. Business Rules

INV-BR-01/02/04/08; PRD-BR-03/05/06. Không dùng 0 làm đại diện UNTRACKED; không fallback nếu tracked thiếu readiness.

Yêu cầu gốc được bảo toàn: Backend xác minh store/product/tracking; trả available và lot hợp lệ theo policy; UNTRACKED trả không áp dụng, không fake zero/stock. Quote không giữ tồn; commit recheck. Test FEFO, expired, cross-store, lỗi dependency fail closed.

## 5. Entity và phụ thuộc

Balance, Lot, Reservation (read), ProductUnit, Group Capability, Order/Stock.

Tham chiếu [05 · Modular Inventory](../05%20%C2%B7%20Modular%20Inventory%20433185022afc81e1b71edbf782a52b1f.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

checkAvailability / proposeAllocation (read contract). Contract logic, method/route/permission code cần đối chiếu source. Xác minh actor, scope, quyền, Capability/readiness trước thao tác, không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | store/product/unit refs, qty, source purpose, effective time |
| Output | tracking applicability, available baseQty, proposed lot allocations, shortages/blockers |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Inventory query service lọc Store và lot trước aggregate; read projection không mutation; consumer recheck khi commit.

## 9. Ngoại lệ và kiểm thử

INSUFFICIENT_STOCK; SETUP_INCOMPLETE; UNIT_INVALID; OUT_OF_SCOPE. Test FEFO, hết hạn, lot khác Store, untracked không tạo movement, dependency lỗi fail closed.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.