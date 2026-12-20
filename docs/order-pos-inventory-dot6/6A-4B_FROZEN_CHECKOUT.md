# 6A-4b — Checkout confirm/fulfill giỏ FROZEN + thanh toán kết hợp + biên nhận snapshot

Trạng thái: IMPLEMENTED_UNVERIFIED (chuẩn bị local, chưa push; chờ Owner
kiểm tra trùng/ghi đè rồi mới push; Muse tests NOT_RUN).
Nền: `muse/order-pos-inventory-dot6` @ `f846d1e` (6A-4a `c9a68d8` +
6 commit AI/Machine không đụng Order/Inventory). Không migration mới:
allocation `V5_149`, hold/claim `V5_150`/`V5_151` đã đủ.

## 1. Phạm vi

- `POST /api/v1/carts/{id}/checkout`
  `{expectedVersion, preparationId, payments:[{method,amount,reference}]}`.
- Chỉ giỏ `FROZEN` còn hạn; hết hạn trả `CART_FROZEN_EXPIRED` và dọn
  hold/claim như 6A-4a. Retry trên giỏ `CONSUMED` cùng preparation +
  cùng payments trả cùng đơn; khác payments trả
  `CART_CHECKOUT_IDEMPOTENCY_CONFLICT`.
- Đường `prepare`/`consume` PREPARED lịch sử và checkout thẳng
  `POST /api/v1/orders` giữ nguyên đến 6B-1 theo quyết định cổng
  Giai đoạn 0; không duy trì logic giá mới song song vì checkout
  frozen dựng đơn từ evidence, không tính lại.

## 2. Confirm/fulfill trên hold/claim đã giữ

- Đơn dựng từ evidence Freeze: tên/SKU/kind, đơn vị bán, hệ số,
  baseQty, giá trước/sau khuyến mãi, snapshot khuyến mãi + trần 50%,
  VAT động (classification/treatment/ratePercent/einvoice + taxable/
  vatAmount), tổng khớp evidence. Không đọc lại giá/khuyến mãi/VAT sống.
- `orderId = frozenOrderId`: claim khuyến mãi chốt ở Freeze theo
  nguồn `ORDER/frozenOrderId` gắn đúng đơn, không claim lại.
- Commit hold CART qua `InventoryHoldApi.commitOwned`: movement SALE,
  COGS (thiếu chứng cứ `lineCogs=null` + `MISSING_COST_EVIDENCE`,
  không ép 0), phân bổ lô ghi `OrderLotAllocation`. Fence nguồn chỉ
  cho commit khi giỏ FROZEN còn hạn, dòng hold khớp snapshot giỏ,
  đơn COMPLETED cùng actor/Điểm và allocation đủ tổng đơn trong cùng
  transaction. Giỏ toàn SERVICE/untracked: không hold vật lý,
  `NO_PHYSICAL_STOCK_REQUIRED`.
- Mọi lỗi rollback toàn bộ: giỏ vẫn FROZEN, hold/claim nguyên vẹn để
  thử lại hoặc Unfreeze. Đơn trạng thái `COMPLETED` (hàng đã giao tại
  quầy; phần nợ là phải thu), không Void — hủy sau hoàn tất đi
  Trả hàng toàn phần + Hoàn tiền ở 6A-5.

## 3. Thanh toán kết hợp + sổ nợ

- Tối đa 2 phần, phương thức khác nhau, chỉ
  `CASH`/`MANUAL_TRANSFER`/`DEBT`, tiền dương scale 2, tổng bằng tổng
  evidence; tổng 0 không cần phần thanh toán. Không giảm giá thủ công.
- Ghi `order_payment_allocations` sequence 1..2 trong cùng
  transaction; `orders.payment_method` là phương thức phần đầu để
  tương thích đọc cũ, allocation là nguồn sự thật thanh toán kết hợp.
- Phần `DEBT` bắt buộc khách trên giỏ, ghi nợ đúng phần nợ qua
  `CustomerDebtApi.chargeForOrder` (idempotent theo orderId).
- Cảnh báo vượt hạn mức nợ: chưa có API hạn mức/số dư nợ trong
  `CustomerDebtApi`/`CustomerApi` ở HEAD này nên `debtLimitWarning`
  đang `false`; cần Finance mở contract đọc hạn mức + số dư mới bật
  cảnh báo thật, không tự suy diễn. Ghi rõ tồn dư, không chặn cứng.
- Ghi sổ: `SalesPostingApi.postSplitSale` — đơn một kênh đi đường
  hiện hữu (paid/receivable); đơn kết hợp thu + nợ cần Accounting ghi
  đè để ghi tách tiền/phải thu, chưa ghi đè thì fail-closed
  `SPLIT_SALE_POSTING_NOT_IMPLEMENTED` và rollback checkout thay vì
  ghi sai toàn bộ vào một kênh. Đây là điểm cần chốt với Accounting
  trước UAT thanh toán kết hợp có ghi sổ hiệu lực.

## 4. Biên nhận từ snapshot

- `OrderReceiptResponse` thêm `payments[]` từ allocation; dòng biên
  nhận hiện đơn vị bán + số lượng bán (Lon/Thùng) thay vì đơn vị cơ
  sở; VAT dòng lấy snapshot VAT động của OrderItem.
- Thu ngân in lại đơn của mình `PAID`/`COMPLETED` kể cả kết hợp/ghi
  nợ. Tên/header/footer Điểm vẫn cấu hình hiện tại (cảnh báo giữ
  nguyên); HTML/PDF + in nhiệt là FE 6B-1 trên contract này.

## 5. Cổng Owner (sau khi duyệt push)

```bash
git fetch origin
git checkout muse/order-pos-inventory-dot6
git pull --ff-only
cd PosAdvance/posadvance-platform
mvn -Dtest=CartCheckout6A4bTest,CartFreeze6A4aTest,CartCalculationServiceTest,PosCatalogServiceTest test
mvn test-compile -fae
# restart Core (khong migration moi)
```

UAT tay tối thiểu: freeze giỏ khuyến mãi + Thùng → checkout tiền mặt
(tồn trừ baseQty, quota giữ nguyên, biên nhận đúng Thùng); freeze →
checkout tiền mặt + nợ (bắt buộc khách, sổ nợ đúng phần nợ, biên nhận
2 phần); bấm checkout lại cùng payments không tạo đơn/trừ tồn/ghi nợ
hai lần; freeze hết hạn checkout bị chặn và bán lại được; unfreeze
sau checkout thất bại vẫn nhả tồn/quota.
