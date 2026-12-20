# Đợt 6 — 6A-6a: Phiếu nhập theo đơn vị giao dịch + lô

> **Trạng thái:** IMPLEMENTED_UNVERIFIED (chuẩn bị local, CHƯA PUSH) | baseline `muse/order-pos-inventory-dot6` @ `b24df36aa0fae72e7d681770d34b3a673952dac1` | migration `V5_154` | tests phía Muse NOT_RUN, chờ Lê duyệt push rồi chạy cổng.
> **Phạm vi:** luồng đầu tiên của 6A-6 theo kế hoạch đã duyệt (mỗi luồng một cổng): **phiếu nhập**. Điều chuyển 2 bước (6A-6b), xuất/kiểm kê (6A-6c) là bước sau, chưa nằm trong bản này. Không merge/deploy.

## 1. Contract phiếu nhập

- Dòng phiếu khai `unitCode` (trống = đơn vị cơ sở), `quantityReceived` và `unitCost` theo **đơn vị giao dịch** (vd nhập 2 Thùng, giá 240.000/Thùng). Backend xác minh cặp (sản phẩm, đơn vị) + khóa FOR SHARE qua `ProductUomQueryApi` của module Product ngay khi tạo phiếu, snapshot `unit_code + conversion_rate + base_unit_code + base_quantity` (cột V5_149) lên dòng phiếu; không tự suy hệ số.
- `baseQuantity = quantityReceived × conversionRate` (scale 4, HALF_UP); giá vốn cơ sở `= unitCost / conversionRate` (scale 4, HALF_UP) dùng cho giá vốn bình quân, lô và movement. `lineTotal` giữ theo đơn vị giao dịch.
- Chế độ theo dõi tồn lấy từ cấu hình đã pin (`ProductConfigurationApi.Snapshot.trackingMode`) tại tạo phiếu và đối chiếu lại tại post:
  - `BATCH`/`LOT_TRACKED`: bắt buộc `lotCode` (kèm `manufacturedAt`/`expiryAt` nếu có, cột mới V5_154). Thiếu mã lô → `RECEIPT_LOT_CODE_REQUIRED`; lô đã hết hạn tại thời điểm nhận → `RECEIPT_LOT_EXPIRED`; hạn dùng không sau ngày sản xuất → `RECEIPT_LOT_EXPIRY_INVALID`.
  - `TRACKED`: không khai lô; khai mã lô → `RECEIPT_LOT_NOT_APPLICABLE` (không im lặng bỏ qua).
  - `UNTRACKED` (SERVICE/không theo dõi tồn): chặn `RECEIPT_UNTRACKED_PRODUCT`, không sinh tồn/movement giả.
  - Đơn vị không hợp lệ/khác Chuỗi → `RECEIPT_UNIT_INVALID`; sản phẩm không thuộc Chuỗi → `RECEIPT_PRODUCT_NOT_FOUND`.

## 2. Post phiếu — nguyên tử, tồn tổng = tồn lô

- Xác minh toàn bộ dòng trước khi ghi bất kỳ tồn nào. Dòng nháp lịch sử thiếu snapshot đơn vị → `RECEIPT_SNAPSHOT_MISSING` (hủy và nhập lại, không suy diễn số cơ sở); snapshot lệch quy đổi → `RECEIPT_SNAPSHOT_MISMATCH`.
- Thứ tự xử lý tăng dần `(productId, lotCode)`; khóa số dư tổng như hiện hữu, khóa `LotBalance` khi cộng vào lô cũ.
- Hàng theo lô: tạo `StockLot` + `LotBalance` mới (`initialQty = baseQuantity`, giá vốn cơ sở, gắn receipt/item, nhà cung cấp, hạn dùng) hoặc cộng `baseQuantity` vào lô cùng mã tại cùng Điểm/sản phẩm. Lô cùng mã phải khớp Chuỗi và hạn dùng/ngày sản xuất đã khai, lệch → `RECEIPT_LOT_METADATA_CONFLICT`; thiếu `LotBalance` → `RECEIPT_LOT_BALANCE_MISSING` fail-closed. `lot_id` ghi ngược lên dòng phiếu.
- Movement `RECEIPT`/`OPENING_BALANCE`: `quantity_delta = baseQuantity`, kèm snapshot `unit_code/transaction_quantity/conversion_rate/base_unit_code/lot_id`, `unit_cost` là giá vốn cơ sở, idempotency key giữ nguyên mẫu cũ. Post lại phiếu đã POSTED vẫn bị chặn như hiện hữu, không cộng tồn hai lần.
- Response dòng phiếu trả thêm `conversionRate/baseUnitCode/baseQuantity/lotId/lotCode/expiryAt`; `unitCode` là đơn vị giao dịch đã snapshot.

## 3. Migration `V5_154`

- Additive: `stock_receipt_items` thêm `lot_code/manufactured_at/expiry_at` + index theo sản phẩm/mã lô.
- Nâng `stock_lots.initial_qty/unit_cost` `numeric(15,4)` → `numeric(19,4)` đồng bộ `LotBalance`/`InventoryBalance` (tồn dư precision ghi nhận ở 6A-1a, trình ở 6A-6). `OrderLotAllocation.allocated_qty` vẫn `numeric(15,4)`, ngoài phạm vi bước này.
- NOTICE đếm dòng phiếu DRAFT thiếu snapshot đơn vị để Owner đọc khi restart Core.

## 4. Tồn dư / bước sau

- 6A-6b điều chuyển 2 bước `IN_TRANSIT` theo cùng snapshot đơn vị/lô; 6A-6c xuất + kiểm kê duyệt 1 cấp. Chưa làm trong bản này.
- Tạo lô thủ công qua `StockLotService.createLot` gắn phiếu POSTED vẫn còn: sau 6A-6a, phiếu nhập hàng theo lô đã tự tạo lô khi post nên đường thủ công chỉ còn cho dữ liệu lịch sử; khóa/thu hẹp ở 6C sau UAT, không gỡ trong bước này để tránh vỡ FE hiện hữu.
- Hai phiếu post đồng thời cùng mã lô mới: unique `(store, product, lot_code)` chặn ở DB và rollback một phiếu; chưa có retry tự động.

## 5. Cổng sau khi Lê duyệt push

```bash
git fetch origin
git checkout muse/order-pos-inventory-dot6
git pull --ff-only
cd PosAdvance/posadvance-platform
mvn -Dtest=StockReceiptPlanner6A6aTest,RefundAllocationPlanner6A5bTest,ReturnQuantityPlanner6A5aTest test
mvn test-compile -fae
# restart Core: Flyway V5_154 trên DB QA, đọc NOTICE draft thiếu snapshot
```

UAT tay: nhập 2 Thùng hàng theo lô (tồn tổng +48 Lon, tồn lô +48, movement snapshot Thùng) → nhập tiếp cùng mã lô cộng dồn → nhập hàng TRACKED không lô → thử thiếu mã lô/hàng theo lô, khai lô cho hàng thường, lô hết hạn đều bị chặn → post lại phiếu đã POSTED không nhân đôi tồn. Xanh mới sang 6A-6b điều chuyển.
