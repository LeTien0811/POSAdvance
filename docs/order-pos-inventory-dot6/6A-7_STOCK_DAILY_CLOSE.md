# Đợt 6 — 6A-7: Chốt ngày kho tính lại sau nháp + đóng dấu khoảng + đối soát

> **Trạng thái:** IMPLEMENTED_UNVERIFIED (chuẩn bị local, CHƯA PUSH) | baseline `muse/order-pos-inventory-dot6` @ `39a730ce913abef76271daaadfa657e3e4b45868` (6A-6c) | migration `V5_157` | tests phía Muse NOT_RUN, chờ Lê duyệt push rồi chạy cổng.
> **Phạm vi:** bước cuối backend Đợt 6 trước FE 6B — chốt ngày kho. Không merge/deploy.

## 1. Vấn đề cũ (Phase 0)

- Nháp chốt chỉ gom movement `SALE` lúc tạo; `POST` chỉ khóa phiếu + đổi `POSTED`, không đọc lại → bán/trả/nhập phát sinh sau nháp bị thiếu trong bản chốt.
- Tạo nháp tải toàn bộ ID movement đã chốt của Điểm về Java để lọc.
- Chưa gồm RETURN/nhập/xuất/điều chuyển/kiểm kê trong cùng hợp đồng đối soát; không đóng dấu khoảng movement đã chốt.

## 2. Hợp đồng 6A-7

- **Cửa sổ chốt:** `[businessDate 00:00, businessDate+1 00:00)` theo `occurred_at`, đóng dấu `movement_window_start_at/movement_window_end_at` (V5_157) + tập movement đã gom ở `stock_daily_close_movement_refs` (unique `movement_id` chống chốt trùng).
- **Mọi loại movement** trong cửa sổ: SALE, SALE_RETURN, RECEIPT, TRANSFER_IN/OUT, ADJUSTMENT_IN/OUT, DAMAGE_OUT, INTERNAL_USE, SUPPLIER_RETURN, OTHER_OUT, OPENING_BALANCE. Aggregate **phía DB** theo (sản phẩm, loại movement): net/vào/ra/count; movement đã thuộc bản chốt khác bị loại bằng `NOT EXISTS` trong query — không tải ID đã chốt về Java nữa (bỏ `findClosedMovementIdsByStoreId`). Chỉ ID trong cửa sổ ngày được tải để ghi refs đóng dấu.
- **Tạo nháp** = bản xem trước tính từ dữ liệu hiện tại. Đã có bản chốt cùng Điểm + ngày thì trả bản đó (unique hiện hữu), không tạo trùng.
- **POST tính lại toàn bộ** tại thời điểm post (Owner decision 7.7): items/refs/tổng/đóng dấu được dựng lại từ movement hiện tại, gồm cả phát sinh sau nháp; refs cũ của chính bản chốt xóa + flush trước khi ghi lại. Post lại bản `POSTED` vẫn bị chặn `DAILY_CLOSE_ALREADY_POSTED`; bản `CANCELLED` không ghi sổ được. Không trừ kho lần 2, không tạo movement mới.
- **Đối soát ba chiều trong module inventory** tại thời điểm chốt, theo từng sản phẩm có movement trong ngày:
  - `balance_discrepancy_qty = tồn tổng hiện tại − Σ quantity_delta toàn thời gian` (movement thiếu/thừa so với tồn).
  - `lot_discrepancy_qty = Σ tồn lô − tồn tổng`, chỉ khi sản phẩm có dòng `lot_balance`; hàng TRACKED không lô để `NULL` (không áp dụng, không bia 0).
  - Dòng chốt lưu thêm bán/trả/vào/ra/net, `closing_on_hand_qty`, `lot_on_hand_qty`; phiếu lưu tổng vào/ra/net + `discrepancy_product_count`.
  - Lệch **chỉ báo cáo** trên bản chốt, không tự sửa tồn, không chặn post — bản chốt là chứng cứ đối soát.
- **Response** thêm `movementWindowStartAt/EndAt`, `totalInQuantity`, `totalOutQuantity`, `netQuantityDelta`, `discrepancyProductCount`; dòng thêm `totalReturnedQty/totalInQty/totalOutQty/netDeltaQty/closingOnHandQty/lotOnHandQty/balanceDiscrepancyQty/lotDiscrepancyQty`. `totalSaleQuantity/totalSoldQty/closedMovementIds` giữ nguyên cho FE cũ.
- Quyền giữ nguyên: tạo/post `INVENTORY_ADJUST` tại Điểm Kinh Doanh qua `StockReceiptAccessPolicy`, đọc `STOCK_DOCUMENT_HISTORY`; tenant scope Chuỗi + Điểm như cũ.

## 3. Migration `V5_157`

- Additive cột đóng dấu/tổng/đối soát trên `stock_daily_closes` + `stock_daily_close_items`. Bản chốt lịch sử giữ `NULL` đóng dấu/đối soát, không backfill suy diễn; nháp lịch sử sẽ được tính lại khi POST.
- NOTICE đếm nháp chưa đóng dấu + bản POSTED lịch sử chưa có đối soát để Owner đọc khi restart Core.

## 4. Tồn dư / bước sau

- Chân đối soát OrderItem snapshot ↔ movement SALE/RETURN chưa nối: cần Order-owned Query API (module inventory không query schema Order theo DEC module boundary); movement SALE/RETURN đã tách riêng trong bản chốt để đối chiếu tay. Đề xuất bước nhỏ riêng ở 6C hoặc khi FE 6B-2 cần màn hình đối soát.
- Movement ghi nhận muộn với `occurred_at` thuộc ngày đã POSTED sẽ không vào bản chốt ngày đó (unique Điểm + ngày) và bị loại khỏi các bản chốt sau bởi refs? Không — nó chưa có ref nên chỉ vào được nếu có bản chốt đúng ngày đó; thực tế nằm ngoài mọi bản chốt. Cần quy trình điều chỉnh ngày sau nếu nghiệp vụ phát sinh; ghi nhận là tồn dư, không tự dời ngày.
- Báo cáo tồn quy đổi đơn vị bán + cảnh báo sắp hết/hết hạn thuộc FE 6B-2 (dữ liệu lô/hạn đã có từ 6A-6).
- `OrderLotAllocation.allocated_qty` vẫn `numeric(15,4)` ngoài phạm vi bước này.

## 5. Cổng sau khi Lê duyệt push

```bash
git fetch origin
git checkout muse/order-pos-inventory-dot6
git pull --ff-only
cd PosAdvance/posadvance-platform
mvn -Dtest=StockDailyClosePlanner6A7Test,StockDocumentScopeTest,StockIssueTakePlanner6A6cTest test
mvn test-compile -fae
# restart Core: Flyway V5_157 trên DB QA, đọc NOTICE nháp/POSTED lịch sử
```

UAT tay: tạo nháp chốt hôm nay → bán thêm 1 đơn + trả 1 món + nhập 1 phiếu → POST: bản chốt gồm cả phát sinh sau nháp, `movementWindowStartAt/EndAt` đúng ngày, `closedMovementIds` đủ, tổng vào/ra/net khớp tay → POST lại bị chặn, tạo nháp cùng ngày trả bản đã POSTED không nhân đôi → sửa lệch tồn cố ý trên DB QA (nếu có dữ liệu test) thì `discrepancyProductCount > 0` và dòng sản phẩm hiện lệch, tồn không bị tự sửa. Xanh mới sang 6B FE POS.
