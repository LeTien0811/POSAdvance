# 6A-4a — Frozen cart: giữ tồn + suất khuyến mãi, Unfreeze, hết hạn

Trạng thái: IMPLEMENTED_UNVERIFIED (Muse tests NOT_RUN, chờ cổng local của Owner).
Nền: `muse/order-pos-inventory-dot6` @ `3e97869` (gồm fix currency `e5a1c03`
và legal documents của Owner). Migration mới `V5_151`.

## 1. Phạm vi bước này

6A-4 được tách nhỏ theo kỷ luật một bước một luồng:

- **6A-4a (bước này):** Freeze/Unfreeze/hết hạn — chốt evidence, claim
  ngân sách khuyến mãi, giữ tồn theo lô, nhả đúng một lần.
- **6A-4b (bước kế, sau cổng 6A-4a xanh):** checkout confirm/fulfill
  trên hold/claim đã giữ, thanh toán kết hợp tối đa 2 phương thức
  (tiền mặt/chuyển khoản thủ công/sổ nợ), biên nhận từ snapshot.
  Trong lúc chờ 6A-4b, `consume` cũ trên giỏ FROZEN bị chặn
  `CART_FROZEN_CHECKOUT_REQUIRED` để không trừ tồn/claim hai lần;
  đường `prepare`/`consume` PREPARED lịch sử giữ nguyên.

## 2. Freeze

- `POST /api/v1/carts/{id}/freeze` `{expectedVersion}` → `Frozen`
  (preparation evidence + `frozenExpiresAt` + `reservationId` +
  `frozenOrderId`). Quyền `POS_OPERATION` + WorkingContext + sở hữu
  giỏ qua `CartAccess` như mọi thao tác giỏ; Chuỗi lấy từ actor.
- TTL mặc định 15 phút (`order.cart.frozen-ttl-minutes`), đồng bộ
  hạn giỏ và hạn hold. Freeze lại cùng version (retry) trả evidence
  đã chốt, không claim/giữ tồn hai lần.
- Thứ tự khóa toàn cục tại Freeze: Product/UOM `FOR SHARE`
  (calculation 6A-3, Product tăng dần) → VAT `FOR SHARE` theo mã
  tăng dần (`VatClassificationApi.lockAndValidateActiveVat`, đối
  chiếu treatment/rate với evidence) → Promotion claim tăng dần
  `promotionId` (tổng giảm theo chương trình, nguồn
  `ORDER`/`frozenOrderId` để hủy đơn 6A-5 release theo đúng nguồn
  hiện hữu) → Inventory balance/lot tăng dần trong hold service.
- Thiếu tồn tại Freeze chặn cứng 409 `INSUFFICIENT_STOCK` (cả khi
  calculation báo thiếu và khi race suất cuối ở hold). Giá chưa cấu
  hình, danh mục/StoreSetting/VAT lỗi chặn như calculation 6A-3.
  Mọi lỗi rollback toàn bộ: không để lại claim/hold/evidence mồ côi.
- Hold chỉ gồm dòng tracked, số lượng cơ sở `baseQuantity` kèm
  snapshot đơn vị bán/hệ số/đơn vị cơ sở (V5_149); SERVICE/
  `trackInventory=false` không tạo hold vật lý, giỏ toàn untracked
  có `reservationId=null`. Hold id = preparationId (xác định, retry
  không tạo hold trùng), `referenceType=CART`, hạn = hạn frozen.
  Hàng theo lô phân bổ FEFO/FIFO hiện hữu, lô quá hạn chặn cứng.
- Evidence ghi thêm metadata dòng (trackInventory, productKind,
  tên, SKU, promotionVersion/itemId) để checkout 6A-4b dựng đơn từ
  snapshot, không tính lại theo cấu hình sống.

## 3. Unfreeze / hủy / hết hạn

- `POST /api/v1/carts/{id}/unfreeze` `{expectedVersion}`: release
  hold + claim idempotent (khóa release xác định theo preparation),
  giỏ về `ACTIVE` sửa tiếp, audit `UNFREEZE`. Hủy giỏ FROZEN cũng
  release trước khi `CANCELLED`.
- Hết hạn: availability đã lọc hold quá `expiresAt` (6A-2) nên tồn
  khả dụng đúng ngay; `FrozenCartExpiryJob` mỗi phút chuyển giỏ quá
  hạn về `ACTIVE`, expire hold và release claim
  `FROZEN_EXPIRED:{cartId}` đúng một lần, audit hệ thống. Đọc giỏ/
  freeze/consume gặp giỏ quá hạn cũng dọn lazy; consume muộn trả
  `CART_FROZEN_EXPIRED`, yêu cầu tính lại.
- Trả hàng sau hoàn tất không hoàn quota (quyết định Đợt 5) không
  qua đường release này.

## 4. Contract liên module mở rộng tại module sở hữu

- Inventory: `InventoryHoldApi.Hold` thêm `reservationId` tùy chọn
  (caller cũ giữ nguyên), `expireDue` đưa lên API cho job hệ thống;
  hold nhận `referenceType=CART` (cờ `checkout-admission-enabled`
  vẫn chỉ gate đường ORDER cutover, Freeze POS là đường giữ tồn
  chính thức nên không phụ thuộc cờ đó); release CART không kèm
  orderId được phép, commit CART thuộc 6A-4b.
- Fence nguồn (`OrderReservationIntegrationFence`): HOLD CART chỉ
  khi giỏ FROZEN còn hạn đúng version, dòng hold khớp snapshot cơ
  sở/đơn vị/cấu hình của giỏ, tracking TRACKED/BATCH/LOT_TRACKED
  (UNTRACKED bị chặn); RELEASE CART cho phép trạng thái FROZEN.
- Migration `V5_151`: `carts.reservation_id/frozen_order_id/
  frozen_expires_at` additive + CHECK trạng thái FROZEN đủ evidence
  + index quét hết hạn + NOTICE đếm giỏ PREPARED lịch sử.

## 5. Cổng Owner

```bash
git fetch origin
git checkout muse/order-pos-inventory-dot6
git pull --ff-only
cd PosAdvance/posadvance-platform
mvn -Dtest=CartFreeze6A4aTest,CartCalculationServiceTest,PosCatalogServiceTest test
mvn test-compile -fae
# restart Core: Flyway V5_151 tren DB QA, doc NOTICE legacy PREPARED
```

Đỏ dừng, gửi log. Xanh mới sang 6A-4b checkout/thanh toán. UAT tay
tối thiểu ở bước này: freeze giỏ có khuyến mãi + Thùng, kiểm tra tồn
khả dụng giảm và quota bị giữ; unfreeze, tồn/quota nhả ngay; freeze
lại rồi chờ/giả lập hết hạn, giỏ về ACTIVE và bán lại được.
