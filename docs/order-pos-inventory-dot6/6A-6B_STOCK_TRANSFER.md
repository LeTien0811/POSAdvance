# Đợt 6 — 6A-6b: Điều chuyển 2 bước theo đơn vị giao dịch + lô

> **Trạng thái:** IMPLEMENTED_UNVERIFIED (chuẩn bị local, CHƯA PUSH) | baseline `muse/order-pos-inventory-dot6` @ `bc305cea1bb974f5798dd4648b51a57cd31e1fbf` | migration `V5_155` | tests phía Muse NOT_RUN, chờ Lê duyệt push rồi chạy cổng.
> **Phạm vi:** luồng thứ hai của 6A-6: **điều chuyển kho 2 bước**. Xuất/kiểm kê (6A-6c), chốt ngày (6A-7) và FE (6B) là bước sau. Không merge/deploy.

## 1. Contract tạo phiếu

- Dòng phiếu khai `unitCode` (trống = đơn vị cơ sở), `quantity` theo **đơn vị giao dịch** (vd chuyển 2 Thùng) và `lotCode` tùy chọn nếu muốn chỉ định một lô nguồn. Backend pin cấu hình nguồn/đích, xác minh cặp (sản phẩm, đơn vị) + khóa FOR SHARE qua `ProductUomQueryApi`, snapshot `unit_code + conversion_rate + base_unit_code + base_quantity` (cột V5_149) và `lot_code` (cột mới V5_155).
- Cấu hình nguồn/đích phải cùng đơn vị cơ sở và chế độ theo dõi tồn; lệch → `TRANSFER_CONFIGURATION_CONVERSION_REQUIRED` như hiện hữu.
- `BATCH`/`LOT_TRACKED`: có thể để trống `lotCode` để dispatch phân bổ tự động FEFO/FIFO theo `pickingPolicy` đã pin; chỉ định lô thì chỉ lấy đúng lô đó. Thiếu/sai picking policy → `TRANSFER_PICKING_POLICY_REQUIRED`.
- `TRACKED`: khai `lotCode` → `TRANSFER_LOT_NOT_APPLICABLE`. `UNTRACKED`/SERVICE → `TRANSFER_UNTRACKED_PRODUCT`, không sinh tồn/movement giả.
- Đơn vị sai/khác Chuỗi → `TRANSFER_UNIT_INVALID`; sản phẩm không thuộc Chuỗi → `TRANSFER_PRODUCT_NOT_FOUND`.

## 2. Dispatch — nguồn → IN_TRANSIT

- Chỉ phiếu `DRAFT`; dòng nháp lịch sử thiếu snapshot → `TRANSFER_SNAPSHOT_MISSING` (hủy và tạo lại, không suy diễn `quantity` là số cơ sở). Snapshot lệch quy đổi → `TRANSFER_SNAPSHOT_MISMATCH`.
- Khóa tồn tổng theo sản phẩm tăng dần, rồi `LotBalance` theo `lotId` tăng dần. Lập kế hoạch phân bổ toàn bộ phiếu trước khi trừ bất kỳ tồn nào.
- Hàng theo lô phân bổ multi-lot FEFO/FIFO trên phần khả dụng `LotBalance.onHandQty - reservedQty`, bỏ lô không `ACTIVE`/đã hết hạn; chỉ định lô hết hạn → `TRANSFER_LOT_EXPIRED`; không đủ lô khả dụng → `TRANSFER_INSUFFICIENT_LOTS` kể cả khi tồn tổng còn đủ nhưng phần còn lại đang giữ cho POS.
- Trừ tồn tổng và tồn lô cùng transaction theo `baseQuantity`; ghi `stock_transfer_item_lot_allocations` (lô nguồn, số cơ sở, giá vốn lô, picking policy). Hàng `TRACKED` có một allocation không lô, giá vốn là giá bình quân nguồn tại dispatch; dispatch không lấy phần tồn POS đang giữ HELD (`TRANSFER_INSUFFICIENT_AVAILABLE`).
- Movement `TRANSFER_OUT`: `quantity_delta = -baseQuantity`, `transaction_quantity = -quantity`, snapshot đơn vị/hệ số/đơn vị cơ sở, `lot_id` khi đúng một lô, `unit_cost` là giá vốn bình quân gia quyền của các allocation. Phiếu chuyển `IN_TRANSIT`; tồn đang chuyển là tổng `base_quantity - received_quantity - returned_quantity` của allocation, không bán được ở cả hai Điểm vì đã trừ nguồn và chưa cộng đích.

## 3. Receive — nhận đủ hoặc từng phần

- `POST /{id}/receive` không body hoặc `items` trống = nhận toàn bộ phần còn lại (giữ tương thích FE hiện hữu).
- Nhận từng phần: `{clientRequestId, items:[{transferItemId, receivedBaseQuantity}]}` với số lượng theo **đơn vị cơ sở**. Nhận thiếu giữ phiếu `IN_TRANSIT`; nhận đủ mọi dòng mới chuyển `RECEIVED`. Nhận vượt phần còn lại → `TRANSFER_RECEIVE_EXCESS`; dòng trùng/không thuộc phiếu → `TRANSFER_RECEIVE_LINE_INVALID`.
- Số nhận của một dòng được chia theo đúng thứ tự allocation đã xuất. Hàng theo lô cộng vào lô đích cùng mã/sản phẩm/Điểm hoặc tạo lô đích mới giữ mã lô, ngày sản xuất, hạn dùng, nhà cung cấp và giá vốn allocation; metadata lô đích lệch → `TRANSFER_LOT_METADATA_CONFLICT`. Tồn tổng đích và tồn lô đích cộng cùng transaction theo giá vốn allocation.
- Lô hết hạn trong lúc đang chuyển vẫn nhận vào tồn đích nhưng không khả dụng để bán (availability loại lô hết hạn); không tự xóa hàng vật lý khỏi chứng từ.
- `clientRequestId` (tùy chọn, `[A-Za-z0-9_-]{1,64}`) làm khóa idempotency cho một lần nhận từng phần: gửi lại cùng khóa trả trạng thái hiện tại, không cộng tồn hai lần. Không dùng lại cùng khóa cho payload nhận khác.
- Movement `TRANSFER_IN` theo từng dòng/lần nhận: `quantity_delta = receivedBaseQuantity`, snapshot đơn vị, `lot_id` đích khi đúng một chunk, giá vốn gia quyền allocation.

## 4. Cancel

- `DRAFT`: hủy không movement như hiện hữu.
- `IN_TRANSIT`: phần chưa nhận (`remaining`) hoàn về đúng lô nguồn + tồn tổng nguồn theo giá vốn allocation, ghi `returned_quantity` và movement `TRANSFER_IN` đảo `TRANSFER_OUT` gốc. Phần đã nhận từng phần ở lại Điểm đích; phiếu chuyển `CANCELLED`.
- `RECEIVED`: vẫn chặn hủy, tạo phiếu điều chuyển ngược như hiện hữu.
- Phiếu `IN_TRANSIT` lịch sử thiếu snapshot: giữ đường nhận đủ/hủy hoàn toàn bộ theo số lượng cũ để không kẹt hàng đang chuyển; nhận từng phần cho phiếu legacy bị chặn `TRANSFER_LEGACY_PARTIAL_RECEIVE_UNSUPPORTED`.

## 5. Migration `V5_155`

- Additive `stock_transfer_items.lot_code`.
- Bảng mới `stock_transfer_item_lot_allocations`: allocation theo dòng/lô nguồn, lô đích, `base/received/returned_quantity`, giá vốn, picking policy; CHECK `received + returned <= base`; unique `(transfer_item_id, sequence_no)` và `(transfer_item_id, source_lot_id)`.
- NOTICE đếm dòng DRAFT/IN_TRANSIT thiếu snapshot để Owner đọc khi restart Core.

## 6. Response

- Dòng phiếu trả thêm `conversionRate/baseUnitCode/baseQuantity/lotId/lotCode/receivedBaseQuantity/inTransitBaseQuantity` và `lotAllocations[]` (lô nguồn/đích, base/received/returned/inTransit, giá vốn, picking policy). `unitCode` là đơn vị giao dịch đã snapshot; dòng lịch sử giữ các trường snapshot `null`, không suy diễn.

## 7. Tồn dư / bước sau

- 6A-6c xuất + kiểm kê duyệt 1 cấp; 6A-7 chốt ngày tính lại movement sau nháp. Chưa làm trong bản này.
- Nhận từng phần chưa có chứng từ hao hụt/điều chỉnh riêng: phần thiếu vẫn nằm `IN_TRANSIT` cho tới khi nhận tiếp hoặc hủy phiếu để hoàn phần còn lại về nguồn.
- `OrderLotAllocation.allocated_qty` vẫn `numeric(15,4)` ngoài phạm vi bước này.

## 8. Cổng sau khi Lê duyệt push

```bash
git fetch origin
git checkout muse/order-pos-inventory-dot6
git pull --ff-only
cd PosAdvance/posadvance-platform
mvn -Dtest=StockTransferPlanner6A6bTest,StockReceiptPlanner6A6aTest,RefundAllocationPlanner6A5bTest test
mvn test-compile -fae
# restart Core: Flyway V5_155 trên DB QA, đọc NOTICE draft/in-transit thiếu snapshot
```

UAT tay: chuyển 2 Thùng hàng theo lô từ Điểm A sang B (dispatch trừ tồn tổng/lô A 48 Lon, B chưa tăng, đang chuyển 48) → nhận từng phần 30 Lon tại B (tồn tổng/lô B +30, đang chuyển 18, phiếu vẫn IN_TRANSIT) → nhận vượt 19 bị chặn → nhận nốt 18 (RECEIVED, tổng A+đang chuyển+B không đổi) → phiếu khác dispatch rồi hủy khi IN_TRANSIT hoàn đúng lô nguồn → hàng TRACKED chuyển theo Thùng không lô → thử khai lô cho TRACKED, chỉ định lô hết hạn, chuyển vượt tồn khả dụng đều bị chặn. Xanh mới sang 6A-6c xuất/kiểm kê.
