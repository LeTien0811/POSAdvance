# Đợt 6 — 6A-2: Inventory availability + reservation theo đơn vị cơ sở/lô

> **Trạng thái:** IMPLEMENTED_UNVERIFIED | nhánh `muse/order-pos-inventory-dot6` trên nền 6A-1b `97db383` | migration mới `V5_150` | tests phía Muse NOT_RUN (không Java/Maven/PostgreSQL local), chờ cổng Owner. Chưa merge/deploy, chưa sang 6A-3.

## 1. Availability là đường đọc tồn thuần, batch, hết N+1

- `InventoryHoldApi.availability(merchant, store, productIds)`: một query
  balance + một query reserved cho cả danh sách (tối đa 100), không còn
  `balanceLocks`/`FOR UPDATE` trên balance, không UPDATE. Reserved chỉ gồm
  hold HELD còn hạn `expiresAt > now` trừ phần commit/release từng phần.
- Transaction vẫn là transaction ghi vì `AuthorizationFenceApi` khóa nguồn
  quyền (merchant/store/binding/membership/role/permission); bản thân đường
  tồn chỉ SELECT thường nên không chạm lỗi PostgreSQL `25006` của read-only
  transaction và không tranh khóa ghi tồn với checkout. Không nới quyền:
  vẫn `INVENTORY_OVERVIEW` + fence như trước.
- `lotAvailability`: một query join `StockLot` + `LotBalance` cho cả trang
  (trước đây query từng lô). `reserved` trừ phần thuộc hold đã quá
  `expiresAt` nên khả dụng đúng ngay cả khi job dọn chưa chạy; lô không
  ACTIVE hoặc quá hạn sử dụng trả `available = 0` (chặn cứng hàng hết hạn,
  khớp `allocateLots`/`consumeOwned`).
- `availabilityByUnit(merchant, store, keys)`: tồn theo đơn vị bán.
  Hệ số quy đổi và `trackInventory` lấy từ `ProductUomQueryApi` của module
  Product (không tự suy hệ số trong Inventory). Trả tồn cơ sở
  onHand/reserved/available + `sellableQuantity` làm tròn xuống scale 4.
  SERVICE/`trackInventory=false` trả trường số lượng `null` = không giới
  hạn bởi tồn, không bịa 0. Đơn vị không hợp lệ/sai tenant trả
  `RESERVATION_UNIT_INVALID`, không lộ dữ liệu Chuỗi khác.

## 2. Hạn giữ tồn tường minh `expires_at` (V5_150)

- `inventory_holds.expires_at timestamptz NOT NULL` + index
  `(status, expires_at)`. Backfill dòng cũ `created_at + 30 phút` (TTL
  thanh toán mặc định hiện hành), NOTICE đếm hold HELD đã quá hạn ngay sau
  backfill. Nếu cấu hình TTL môi trường khác 30, hold HELD cũ lệch hạn tối
  đa bằng chênh lệch cấu hình — đọc NOTICE khi restart Core.
- `Hold.expiresAt` tùy chọn: Freeze (6A-4) truyền hạn 15 phút; để trống
  dùng `inventory.reservation.payment-ttl-minutes` như cũ. Hạn phải sau
  thời điểm tạo, sai trả `RESERVATION_INVALID_EXPIRY`.
- Mọi đường kiểm tra hạn (`ReservedQuantityQuery`, transition,
  partialTransition, phân bổ lô) lọc theo `expiresAt` thay cho
  `createdAt + TTL` suy ra. Nửa khoảng [createdAt, expiresAt): đúng mốc
  expiresAt là đã hết hạn.

## 3. Job dọn hết hạn

- `InventoryHoldExpiryJob`: mỗi phút (cấu hình
  `inventory.reservation.expiry-job.delay-ms`, tắt bằng
  `inventory.reservation.expiry-job.enabled=false`) quét tối đa
  10 batch × 100 hold HELD quá hạn, cũ nhất trước.
- Mỗi hold một transaction qua `InventoryHoldService.expireDue`: khóa
  header, còn HELD + quá hạn mới nhả phần lô còn lại (trừ commit/release
  từng phần), chuyển `EXPIRED`, `terminalKey = EXPIRE_JOB:{id}`, version+1.
  Job chạy chồng/chạy lại là no-op, không nhả hai lần. Một hold lỗi dữ
  liệu chỉ ghi log, không chặn hold khác.
- Availability không phụ thuộc job; job chỉ chốt trạng thái và trừ cột
  `reserved_qty` thật trên lô. Phân bổ lô cho hold mới cũng trừ phần
  reserved của hold hết hạn nên suất cuối không bị chặn chờ job.
- Claim khuyến mãi của giỏ frozen chưa release ở bước này: claim hiện
  không có hạn riêng, nguồn giỏ frozen sinh ở 6A-4 và release theo
  `releaseForSource(..., "FROZEN_EXPIRED:{cartId}")` tại đó. Job tồn
  không tự suy nguồn claim.

## 4. Snapshot đơn vị trên hold line

- `Line` thêm `unitCode/transactionQuantity/conversionRate/baseUnitCode`
  all-or-none; `quantity` giữ nghĩa số cơ sở. Backend kiểm tra
  `quantity = transactionQuantity × conversionRate` (scale 4 HALF_UP),
  hệ số >= 1, và đối chiếu hệ số/đơn vị cơ sở với `ProductUomQueryApi`
  (`RESERVATION_UNIT_SNAPSHOT_MISMATCH` khi lệch). Ghi xuống cột snapshot
  V5_149 của `inventory_hold_lines` gồm `base_quantity = quantity`.
- Caller cũ không truyền snapshot vẫn chạy; hash idempotency giữ nguyên
  dạng cũ cho payload không snapshot/không hạn tường minh nên retry hold
  tạo trước 6A-2 vẫn khớp. `State` trả thêm `expiresAt` và snapshot từng
  dòng.
- SERVICE/`trackInventory=false` vẫn không tạo reservation vật lý
  (`UNTRACKED_REQUIRES_NO_PHYSICAL_HOLD` như cũ); availabilityByUnit là
  đường đọc duy nhất trả không-giới-hạn cho nhóm này.
- Phân bổ lô giữ FEFO/FIFO hiện hữu theo cấu hình đã chốt, chặn cứng lô
  quá hạn; candidate lot lấy một query cho cả hold, cache cấu hình gốc
  theo (product, configuration) thay vì tra từng lô.

## 5. Kiểm chứng

- `InventoryAvailability6A2Test`: biên hết hạn nửa khoảng, quy đổi số bán
  được Lon/Thùng làm tròn xuống, đầu vào sai bị chặn.
- `InventoryHoldServicePgAuditTest` mở rộng: hold quá hạn không trừ
  availability/lotAvailability trước khi job chạy, `expireDue` nhả lô đúng
  một lần; availabilityByUnit Thùng=24 Lon + snapshot hold lưu/đọc lại +
  snapshot sai hệ số bị chặn; lô quá hạn sử dụng bị chặn cứng; hai hold
  tranh suất cuối chỉ một thành công, tồn không âm.
- PgTest tự skip khi không tới được PostgreSQL QA — skip không phải PASS.
  PgTest cần DB đã chạy `V5_150` (restart Core trước, Flyway tắt trong
  test).

## 6. Cổng Owner

```bash
git fetch origin
git checkout muse/order-pos-inventory-dot6
git pull --ff-only
cd PosAdvance/posadvance-platform
mvn test-compile -fae
# restart Core: Flyway V5_150 tren DB QA, doc NOTICE HELD/already due
mvn -Dtest=InventoryAvailability6A2Test,InventoryHoldServicePgAuditTest,SnapshotMapping6A1bTest test
```

Xanh mới sang 6A-3 (cart/POS catalog Backend). Đỏ ở migration: gửi nguyên
văn lỗi + NOTICE, không Flyway repair, không sửa `V5_150` đã áp thành
công; vá bằng migration mới phối hợp số (đợt 6 từ `V5_149`, DOT né
`V5_160+`).

**Tồn dư ghi nhận:** `OrderLotAllocation.allocated_qty` +
`StockLot.initial_qty` còn `numeric(15,4)` (trình từ 6A-1a, ngoài phạm vi
đã duyệt); `InventoryHoldService.normalize` vẫn chặn phần nguyên số cơ sở
> 15 chữ số khớp giới hạn đó. Claim khuyến mãi frozen release thuộc 6A-4.
