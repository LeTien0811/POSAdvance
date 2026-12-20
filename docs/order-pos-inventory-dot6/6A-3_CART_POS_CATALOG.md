# 6A-3 — Cart/POS catalog Backend: barcode, StoreSetting, giá, khuyến mãi, VAT, tồn theo đơn vị

Trạng thái: IMPLEMENTED_UNVERIFIED (Muse tests NOT_RUN, chờ cổng local của Owner).
Nền: `muse/order-pos-inventory-dot6` @ `520346b`. Không migration mới
(cột snapshot đơn vị đã có ở `V5_149`, hạn hold ở `V5_150`).

## 1. POS catalog / quét mã

- `GET /api/v1/pos/catalog?storeId=&keyword=&categoryId=&page=&size=`
  (size 1..100, mặc định 50) và
  `GET /api/v1/pos/catalog/scan?storeId=&code=`.
- Quyền `POS_OPERATION` tại đúng Điểm Kinh Doanh qua `CartAccess`
  (JWT + WorkingContext + AuthorizationFence + shift gate). Chuỗi
  Kinh Doanh lấy từ actor đã xác minh, client không gửi merchantId,
  không đòi quyền quản trị giá.
- Catalog chỉ hiện Product ACTIVE được bán (`selling_enabled`) và
  hiển thị POS (`pos_visible`) tại Điểm, lọc trước phân trang ở
  module Product; sản phẩm thuộc danh mục đã ngưng bị ẩn khỏi lưới.
  Mỗi item: ảnh `imageUrl` (FE render qua thumbnail helper, không
  lọc `media_asset`), danh mục, `defaultUnitCode` (đơn vị bán mặc
  định, thiếu thì đơn vị cơ sở) và mọi đơn vị bán kèm barcode, hệ
  số quy đổi, giá bốn tầng đúng đơn vị **trước** khuyến mãi/VAT,
  tồn khả dụng theo đơn vị bán (`sellableQuantity`, null = không
  giới hạn với SERVICE/không theo dõi tồn) và `stockStatus`
  (`IN_STOCK`/`OUT_OF_STOCK`/`UNTRACKED`).
- Giá 0 đã cấu hình trả `priceConfigured=true, effectivePrice=0`;
  chưa cấu hình trả `effectivePrice=null, priceStatus=PRICE_NOT_CONFIGURED`.
- Quét barcode đúng đơn vị (Thùng ra Thùng), SKU về đơn vị cơ sở.
  Không tồn tại/khác Chuỗi: 404 `POS_SCAN_NOT_FOUND`. Trùng mã:
  409 `PRODUCT_SCAN_CODE_AMBIGUOUS`. Sản phẩm chưa bán được vẫn trả
  `effectiveSellable=false` + `sellableReason`
  (`PRODUCT_INACTIVE`/`CATEGORY_INACTIVE`/`STORE_NOT_SELLING`/
  `POS_HIDDEN`/`PRODUCT_NOT_SELLABLE`) để FE báo rõ, không cho thêm giỏ.

## 2. Giỏ theo (productId, unitCode)

- `Add`/`Quantity` nhận thêm `unitCode` tùy chọn (trống = đơn vị cơ
  sở, tương thích caller cũ). Hai đơn vị của cùng sản phẩm là hai
  dòng; thêm trùng product+unit gộp số lượng vào một dòng (khóa
  idempotency chuyển sang lần thêm gần nhất). Đổi đơn vị: quantity
  là số theo đơn vị mới, không tự quy đổi ngược; trùng đơn vị với
  dòng khác trả 409 `CART_LINE_UNIT_CONFLICT`.
- Snapshot đơn vị `unit_code/conversion_rate/base_unit_code/
  base_quantity` ghi vào `cart_lines` mỗi lần thêm/đổi.
- `Line.calculation` + `View.totals` do Backend tính một lượt batch
  cho cả giỏ (`CartCalculationService`), số lệnh gọi liên module cố
  định, không N+1 theo dòng:
  1. Product ACTIVE + danh mục ACTIVE + StoreSetting bán/hiển thị
     POS (batch mới `ProductCatalogQueryApi.findStoreSellableSettings`
     tại module Product sở hữu; tắt/ẩn trả 409
     `CART_PRODUCT_NOT_SELLABLE_AT_STORE`).
  2. Xác minh đơn vị qua `ProductUomQueryApi` (khóa FOR SHARE trong
     transaction ghi).
  3. Giá bốn tầng `PricingQueryApi.resolveEffectivePrices` đúng đơn
     vị; bất kỳ dòng chưa cấu hình giá chặn 409
     `PRICE_NOT_CONFIGURED`, không bịa 0.
  4. Khuyến mãi `PromotionEvaluationApi.evaluateBatch` đúng
     product+unit+quantity (Lon không áp Thùng, không chồng, trần
     50% + `cappedByLegalLimit` do engine Price cưỡng chế).
  5. VAT động: phân loại của Product qua `VatClassificationApi`
     (ACTIVE + cửa sổ hiệu lực đóng hai đầu theo ngày
     Asia/Ho_Chi_Minh; thiếu mã 409 `VAT_CLASSIFICATION_NOT_CONFIGURED`,
     ngưng/hết hiệu lực 409 `VAT_CLASSIFICATION_UNAVAILABLE`), tính
     trên số tiền sau khuyến mãi qua `TaxCalculationFacade`.
     `TaxQuoteLineRequest` mở rộng additive
     `vatClassificationCode/vatTaxTreatment/vatRatePercent/
     vatRateFraction/vatEinvoiceTaxCode`; Tax Core đối chiếu
     (TAXABLE>0 → TAXABLE_RATE, TAXABLE 0 → ZERO_RATE, EXEMPT →
     NON_TAXABLE, NOT_DECLARED → OUT_OF_SCOPE; rate lệch nhau hoặc
     EXEMPT/NOT_DECLARED mang rate → `TAX_CLASSIFICATION_INVALID`)
     và hồ sơ Chuỗi vẫn quyết định phương pháp + chính sách giá
     gồm/chưa gồm VAT. DIRECT_METHOD vẫn fail-closed.
  6. Tồn `InventoryHoldApi.availabilityByUnit` batch; thiếu tồn chỉ
     `sufficientStock=false` cảnh báo ở giỏ, chặn cứng tại Freeze
     6A-4. Null = không giới hạn.
- Tiền dòng scale 2 HALF_UP; thuế làm tròn VND nguyên theo Tax
  Core hiện hữu. Totals cộng từ dòng/evidence, không tính lại ở FE.
- Không giảm giá thủ công: `orderLevelDiscount > 0` bị chặn
  `MANUAL_DISCOUNT_NOT_SUPPORTED` tại lõi calculation; giỏ luôn
  discount toàn đơn 0. `TaxPriceCalculator` nhận giá 0 đã cấu hình
  (vẫn chặn âm/null).
- Prepare chốt evidence calculation (đơn vị/giá/khuyến mãi/VAT) +
  tổng payable; consume tính lại đối chiếu evidence, lệch trả 409
  `CART_PREPARATION_CHANGED`, và truyền `sellingUnitCode` vào
  checkout lõi chung. Evidence cũ thiếu calculation bị chặn rõ,
  sửa giỏ để prepare lại.
- Đọc giỏ (view) khi giá/cấu hình vừa đổi: calculation/totals để
  trống thay vì khóa đường xóa dòng/hủy giỏ; add/quantity/prepare
  vẫn chặn cứng với mã lỗi rõ ràng. Giỏ PREPARED hiện evidence đã
  lưu, không tính lại live.

## 3. Tồn dư ghi rõ

- Catalog lọc danh mục ngưng ở tầng POS service sau phân trang của
  module Product: trang có thể ngắn và `totalElements` có thể đếm
  thừa sản phẩm thuộc danh mục ngưng khi không truyền categoryId.
  Sửa đúng cần lọc category ACTIVE trước phân trang tại module
  Product/Category (việc riêng, không mở query chéo schema ở 6A-3).
  Giỏ vẫn chặn cứng danh mục ngưng.
- Freeze giữ tồn/suất khuyến mãi + Unfreeze + thanh toán kết hợp
  tối đa 2 phương thức + sổ nợ là 6A-4; consume hiện tại vẫn tiền
  mặt qua lõi checkout chung nhưng đã đúng đơn vị bán.
- `OrderLotAllocation.allocated_qty` + `StockLot.initial_qty` còn
  `numeric(15,4)` (trình Owner ở cổng phù hợp).

## 4. Cổng Owner

```bash
git fetch origin
git checkout muse/order-pos-inventory-dot6
git pull --ff-only
cd PosAdvance/posadvance-platform
mvn -Dtest=CartCalculationServiceTest,PosCatalogServiceTest,CreditMethodDynamicVatTest,TaxPriceCalculatorTest,InventoryAvailability6A2Test,SnapshotMapping6A1bTest test
mvn test-compile -fae
```

Đỏ dừng, gửi log. Không migration nên không cần restart Core cho
6A-3; PgTest trong danh sách cần DB đã chạy `V5_150` (skip không
phải PASS). Xanh mới sang 6A-4.
