# Đợt 6 — 6A-6c: Xuất kho + kiểm kê theo đơn vị giao dịch/lô, duyệt kiểm kê 1 cấp

> **Trạng thái:** IMPLEMENTED_UNVERIFIED (chuẩn bị local, CHƯA PUSH) | baseline `muse/order-pos-inventory-dot6` @ `187666188f378007182ca7e67a6def71c49eb0a3` | migration `V5_156` | tests phía Muse NOT_RUN, chờ Lê duyệt push rồi chạy cổng.
> **Phạm vi:** luồng cuối của 6A-6: **phiếu xuất** và **kiểm kê**. Chốt ngày (6A-7) và FE (6B) là bước sau. Không merge/deploy.

## 1. Phiếu xuất

- Dòng phiếu khai `unitCode` (trống = đơn vị cơ sở), `quantityIssued` theo **đơn vị giao dịch** (vd xuất 2 Thùng), `lotCode` tùy chọn chỉ định lô. Backend pin cấu hình, xác minh + khóa FOR SHARE cặp (sản phẩm, đơn vị) qua `ProductUomQueryApi`, snapshot `unit_code + conversion_rate + base_unit_code + base_quantity` (V5_149) và `lot_code` (V5_156).
- `BATCH`/`LOT_TRACKED`: để trống `lotCode` thì post phân bổ multi-lot FEFO/FIFO theo `pickingPolicy` đã pin; chỉ định lô thì chỉ lấy đúng lô. Khác bán/điều chuyển, xuất hủy/trả nhà cung cấp là chứng từ vật lý nên **lô hết hạn vẫn xuất được** (FEFO lấy lô hết hạn trước), nhưng chỉ trên phần khả dụng `onHand - reserved`, không lấy phần POS đang giữ HELD.
- `TRACKED`: khai lô → `ISSUE_LOT_NOT_APPLICABLE`; post không lấy phần HELD (`ISSUE_INSUFFICIENT_AVAILABLE`). `UNTRACKED`/SERVICE → `ISSUE_UNTRACKED_PRODUCT`, không sinh tồn/movement giả.
- Post nguyên tử: xác minh snapshot toàn phiếu trước khi trừ tồn; nháp lịch sử thiếu snapshot fail-closed `ISSUE_SNAPSHOT_MISSING`; khóa tồn tổng theo sản phẩm → tồn lô theo `lotId`; trừ tồn tổng + tồn lô cùng transaction theo `baseQuantity`; movement theo từng lô mang snapshot đơn vị + `lot_id` + giá vốn lô, idempotency key theo dòng/lô. Post lại phiếu POSTED vẫn bị chặn.

## 2. Kiểm kê + duyệt 1 cấp

- Dòng phiếu khai `unitCode` (trống = cơ sở), `actualQuantity` theo **đơn vị giao dịch** (được phép 0), `lotCode` tùy chọn. Ba cột `system/actual/difference_quantity` lưu **số cơ sở**; snapshot đơn vị/hệ số/đơn vị cơ sở + `lot_code`. Chỉ định lô thì số hệ thống là tồn của đúng lô đó; không chỉ định thì là tồn tổng. Trùng (sản phẩm, lô) trong một phiếu → `STOCK_TAKE_DUPLICATE_LINE`.
- Luồng duyệt 1 cấp theo Owner decision Đợt 6: `DRAFT → POST /{id}/approve → APPROVED → POST /{id}/post → POSTED`, quyền `STOCKTAKE_MANAGEMENT` tại Điểm Kinh Doanh, ghi `approved_by/approved_at`. Chưa duyệt mà ghi sổ → `STOCK_TAKE_APPROVAL_REQUIRED`. Hủy được ở DRAFT/APPROVED, không hủy POSTED.
- Post nguyên tử, khóa tồn tổng → tồn lô. Tồn hiện tại phải khớp số hệ thống lúc lập phiếu (theo lô hoặc tổng), lệch → `STOCK_TAKE_BALANCE_CHANGED` (hủy, kiểm lại; không ghi chênh lệch từ phiếu cũ). Nháp lịch sử thiếu snapshot → `STOCK_TAKE_SNAPSHOT_MISSING`.
- Chênh lệch tăng hàng theo lô bắt buộc chỉ định lô đích đang tồn tại (`STOCK_TAKE_LOT_REQUIRED_FOR_INCREASE`), cộng tồn lô + tồn tổng theo giá vốn lô, giá bình quân tổng tính lại. Không tự tạo lô/metadata giả.
- Chênh lệch giảm hàng theo lô phân bổ FEFO/FIFO trên phần khả dụng (lô hết hạn vẫn giảm được vì là hàng vật lý thiếu), movement `ADJUSTMENT_OUT` theo từng lô. Hàng `TRACKED` giảm không lấy phần HELD. Chênh lệch 0 không sinh movement.
- Movement mang snapshot đơn vị, `transaction_quantity = chênh lệch cơ sở / hệ số`, `lot_id` khi theo lô.

## 3. Migration `V5_156`

- Additive `lot_code` trên `stock_issue_items` + `stock_take_adjustment_items`; `approved_by_membership_id/approved_at` trên `stock_take_adjustments`. Trạng thái `APPROVED` thêm vào enum `StockDocumentStatus` (cột varchar hiện hữu).
- NOTICE đếm dòng nháp xuất/kiểm kê thiếu snapshot để Owner đọc khi restart Core.

## 4. Response

- Dòng xuất/kiểm kê trả thêm `conversionRate/baseUnitCode/lotId/lotCode` (xuất thêm `baseQuantity`); `unitCode` là đơn vị giao dịch đã snapshot. Ba số lượng kiểm kê là số cơ sở. Phiếu kiểm kê trả thêm `approvedByMembershipId/approvedAt`.

## 5. Tồn dư / bước sau

- 6A-7 chốt ngày tính lại movement sau nháp; 6B FE POS/kho. Chưa làm trong bản này.
- Kiểm kê tăng không tạo lô mới: hàng thừa chưa rõ lô phải nhập qua phiếu nhập có mã lô/hạn dùng rồi mới kiểm kê, hoặc chỉ định lô đích hiện hữu.
- `OrderLotAllocation.allocated_qty` vẫn `numeric(15,4)` ngoài phạm vi bước này.

## 6. Cổng sau khi Lê duyệt push

```bash
git fetch origin
git checkout muse/order-pos-inventory-dot6
git pull --ff-only
cd PosAdvance/posadvance-platform
mvn -Dtest=StockIssueTakePlanner6A6cTest,StockTransferPlanner6A6bTest,StockReceiptPlanner6A6aTest test
mvn test-compile -fae
# restart Core: Flyway V5_156 trên DB QA, đọc NOTICE nháp thiếu snapshot
```

UAT tay: xuất 2 Thùng hàng theo lô (tồn tổng/lô −48 Lon, movement theo lô) → xuất chỉ định lô hết hạn cho hủy hàng được, xuất vượt khả dụng/khai lô cho TRACKED bị chặn → kiểm kê theo Thùng chênh lệch giảm (duyệt rồi mới ghi sổ được, chưa duyệt bị chặn) → kiểm kê tăng chỉ định lô đích cộng đúng lô, tăng không lô bị chặn → sửa tồn sau khi lập phiếu rồi ghi sổ bị `STOCK_TAKE_BALANCE_CHANGED`. Xanh mới sang 6A-7 chốt ngày.
