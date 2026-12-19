# Đợt 6 — 6A-1a: Contract snapshot + migration additive `V5_149`

> **Trạng thái:** IMPLEMENTED_UNVERIFIED | nhánh `muse/order-pos-inventory-dot6` tạo từ candidate `muse/candidate-dot3b-4-5` @ `5bad8447aa6ad6719bc5797a906e5f226a5a58a0` | migration cao nhất trước 6A-1a là `V5_148`, đợt 6 lấy `V5_149` (DOT/Codex né `V5_160+` nếu có migration riêng) | tests phía Muse NOT_RUN (không có Java/Maven/PostgreSQL local), chờ cổng Owner.
> **Phạm vi 6A-1a:** contract văn bản + một lớp dữ liệu additive. Chưa đổi logic bán, chưa entity/DTO/mapper snapshot (6A-1b), chưa availability/cart/freeze/checkout (6A-2 → 6A-4). Không DROP cột/bảng cũ, không sửa migration đã chạy, không backfill suy diễn.

## 1. Quyết định cổng ra Giai đoạn 0 (Owner, 2026-12-20)

1. `LotBalance.onHandQty/reservedQty` nâng `numeric(15,4)` → `numeric(19,4)` trong `V5_149`, đồng bộ `InventoryBalance`/`InventoryMovement`. Entity `LotBalance` đổi precision tương ứng ngay trong 6A-1a để Hibernate `ddl-auto=validate` không lệch schema; đây là ngoại lệ mapping duy nhất của 6A-1a.
2. Checkout thẳng `POST /api/v1/orders` giữ tạm đến hết 6B-1 để không vỡ FE/test hiện hữu. Ở 6A-4 phải đưa về dùng chung một lõi thứ tự khóa/giá/khuyến mãi/tồn với đường Freeze → checkout confirm/fulfill; không duy trì hai logic song song. Sau khi FE POS chuyển hẳn sang cart server ở 6B-1 thì khóa/thu hẹp đường thẳng.
3. VAT động: tên contract thật trong source là `VatClassificationApi` (module Product), không phải `VatClassificationQueryApi`. Cách nối với `TaxCalculationFacade` ghi ở Mục 4 trước khi ghi cột snapshot.
4. Cổng nền `mvn test-compile -fae` trên `5bad844` do Owner chạy local (Muse không có Java/Maven nên ghi NOT_RUN, không tự suy diễn xanh). Nhánh đợt 6 đã tạo từ đúng SHA đã xác minh trên remote.

## 2. Nguyên tắc snapshot xuyên suốt

- Khóa định danh giao dịch: `(merchant_id, product_id, unit_code)`. Cột lịch sử `merchant_product_id`/`variant_id` giữ nguyên giá trị `product_id` hiện hữu; 6A-1a không đổi tên cột, không đổi giá trị.
- Mọi snapshot đơn vị mới theo mẫu **all-or-none**: hoặc đủ `unit_code + conversion_rate + base_unit_code + base_quantity` (kèm `transaction_quantity` ở bảng mà cột số lượng cũ là số cơ sở), hoặc cả nhóm NULL = dòng lịch sử chưa có snapshot. DB CHECK cưỡng chế mẫu này; code ghi một phần sẽ bị chặn thay vì lưu snapshot thiếu.
- `conversion_rate >= 1` (đơn vị cơ sở là đơn vị tồn nhỏ nhất), `numeric(19,6)`. Số lượng `numeric(19,4)`. Tiền `numeric(19,4)`, BigDecimal only.
- `base_quantity = transaction_quantity × conversion_rate`, làm tròn về scale 4 theo quy tắc hiện hữu của module sở hữu khi ghi (6A-3/6A-4/6A-6 chốt rounding mode trong code + test; DB không CHECK đẳng thức vì tích scale 4×6 có thể vượt scale 4). Trả hàng một phần nhiều lần cộng dồn theo đơn vị bán gốc, trần tích lũy không vượt số đã bán (6A-5).
- SERVICE / `trackInventory=false`: snapshot đơn vị vẫn ghi (conversion 1, base = selling) để đơn cũ đọc được, nhưng không tạo reservation/movement giả.
- Dòng cũ NULL snapshot: đọc lịch sử giữ nguyên, không suy diễn hệ số/giá/VAT/lô. `V5_149` chỉ RAISE NOTICE số dòng NULL theo từng bảng để Owner đọc khi restart Core; không dừng Flyway vì dữ liệu lịch sử thiếu snapshot là trạng thái đã biết từ Giai đoạn 0.
- Không FK xuyên module mới. FK duy nhất thêm mới là trong cùng schema Order (`order_payment_allocations.order_id → orders.id`), theo tiền lệ `order_items`.

## 3. Cột additive theo bảng (`V5_149`)

| Bảng | Cột mới | Ngữ nghĩa |
|---|---|---|
| `order_schema.cart_lines` | `unit_code varchar(32)`, `conversion_rate numeric(19,6)`, `base_unit_code varchar(32)`, `base_quantity numeric(19,4)` | `quantity` hiện hữu là số lượng theo `unit_code` bán từ 6A-3; dòng cũ NULL = chưa snapshot. Index `(cart_id, product_id, unit_code)` phục vụ giỏ hai dòng Lon/Thùng; không unique vì cart line có vòng đời/status. |
| `catalog_schema.inventory_hold_lines` | `unit_code`, `transaction_quantity numeric(19,4)`, `conversion_rate`, `base_unit_code`, `base_quantity` | `quantity` hiện hữu là số cơ sở đã giữ; khi có snapshot DB CHECK `base_quantity = quantity`. `unit_code/transaction_quantity` là đơn vị bán/giao dịch gốc để Unfreeze/expire/fulfill đối soát. |
| `catalog_schema.inventory_movements` | `unit_code`, `transaction_quantity`, `conversion_rate`, `base_unit_code`, `lot_id varchar(255)` | `quantity_delta` hiện hữu là delta cơ sở có dấu; `transaction_quantity` cùng dấu. `lot_id` NULL cho hàng không theo lô/SERVICE. Index `(store_id, merchant_product_id, lot_id)`. |
| `catalog_schema.stock_receipt_items` | `unit_code`, `conversion_rate`, `base_unit_code`, `base_quantity`, `lot_id` | `quantity_received` là số giao dịch từ 6A-6; nhập Thùng ghi baseQty + lô nguyên tử. |
| `catalog_schema.stock_transfer_items` | như trên | Snapshot đi theo phiếu qua `IN_TRANSIT`; nhận tại Điểm đích không suy diễn lại hệ số/lô. |
| `catalog_schema.stock_issue_items` | như trên | Xuất theo đơn vị giao dịch, trừ tồn cơ sở theo lô. |
| `catalog_schema.stock_take_adjustment_items` | `unit_code`, `conversion_rate`, `base_unit_code`, `lot_id` | Ba cột `system/actual/difference_quantity` hiện hữu giữ là số cơ sở; không thêm `base_quantity` trùng nghĩa. Kiểm kê theo lô ghi `lot_id`, duyệt 1 cấp ở 6A-6. |
| `catalog_schema.lot_balances` | đổi kiểu `on_hand_qty`, `reserved_qty` → `numeric(19,4)` | Quyết định Owner Mục 1.1; widening, không mất dữ liệu. |
| `order_schema.order_items` | `vat_classification_code varchar(32)`, `vat_tax_treatment varchar(16)`, `vat_rate_percent numeric(5,2)`, `vat_einvoice_tax_code varchar(32)` | Snapshot VAT động, xem Mục 4. Cột cũ `vat_rate numeric(6,4)` là rateFraction, `taxable_base`, `vat_amount`, `tax_category`, `tax_rate_code`, `tax_rule_id/version`, `legal_reference` giữ nguyên vai trò. |
| `order_schema.order_payment_allocations` (bảng mới) | `id uuid PK`, `order_id uuid FK orders`, `merchant_id`, `store_id`, `payment_method varchar(32)`, `amount numeric(19,4)`, `sequence_no int`, `reference varchar(255)`, `created_at timestamptz` | Thanh toán kết hợp tối đa 2 phương thức: `sequence_no IN (1,2)`, unique `(order_id, sequence_no)`, method chỉ `CASH`/`MANUAL_TRANSFER`/`DEBT`, `amount >= 0`. Đơn cũ không có dòng allocation = thanh toán một phương thức theo `orders.payment_method` lịch sử. Tổng allocation = tổng đơn do 6A-4 cưỡng chế trong transaction + test (DB không CHECK xuyên bảng). |

CHECK all-or-none + `conversion_rate >= 1` + số lượng cơ sở không âm áp cho cart/hold/movement/stock item (movement `transaction_quantity` có dấu nên chỉ CHECK conversion và all-or-none, không CHECK dấu). Tên constraint tiền tố `ck_v5149_...` để nhận diện và gỡ được ở đợt cleanup sau UAT.

## 4. Contract VAT động — tên thật và cách nối

### 4.1. Nguồn phân loại VAT: `VatClassificationApi` (Product)

- Interface: `com.posadvance.platform.product.api.VatClassificationApi`; implementation `VatClassificationService` + `VatClassificationStore` đọc `product_schema.vat_classifications` (V5_142). Không tồn tại interface tên `VatClassificationQueryApi` trên `5bad844`; không tạo alias trùng.
- `VatSummaryView(code, legacyEnumCode, name, description, taxTreatment, ratePercent, rateFraction, einvoiceTaxCode, effectiveFrom, effectiveTo, status, version, hasDependencies, effectiveFromEditable)`.
- Đọc theo mã: `findSummariesByCodes(Collection<String>)` nhận cả `code` mới lẫn `legacy_enum_code`, không lọc status/hiệu lực (đọc lịch sử). Chọn được: `findAllActiveVatClassifications()` (ACTIVE + cửa sổ hiệu lực đóng hai đầu theo ngày Asia/Ho_Chi_Minh).
- Khóa trước khi tạo tham chiếu mới: `lockAndValidateActiveVat(code)` — `FOR SHARE` + xác minh ACTIVE/còn hiệu lực trong transaction ghi của caller. Đây là mắt xích VAT trong thứ tự khóa toàn cục tại Freeze (Product/UOM/VAT `FOR SHARE` → Promotion claim → Inventory).
- Bất biến: `code/taxTreatment/ratePercent` không đổi sau tạo; đổi chính sách thì tạo mã mới. `EXEMPT`/`NOT_DECLARED` có `ratePercent = rateFraction = NULL` tuyệt đối; `TAXABLE` ratePercent 0..100, `rateFraction = ratePercent / 100`.
- Product tham chiếu bằng `products.vat_classification_code`. Enum legacy `VatClassification` (RATE_0/5/8/10/KCT/KKKNT) và `TaxPriceCalculator` trong module Price là đường cũ: 6A-3 phải ngừng dùng enum này cho POS calculation và sửa chặn giá 0; 6A-1a không sửa code đó.

### 4.2. Tính thuế: `TaxCalculationFacade` (Accounting)

- Interface: `com.posadvance.platform.accounting.api.tax.TaxCalculationFacade#calculateTaxQuote(TaxQuoteRequest)`. Đây là Tax Core quyết định phương pháp tính theo hồ sơ người nộp thuế của Chuỗi, rule/version và bằng chứng pháp lý; Order không tự tính VAT bằng enum.
- Hiện trạng trên `5bad844`: `OrderCalculationServiceImpl` đã gọi facade, nhưng `TaxQuoteLineRequest` chưa mang `vatClassificationCode/taxTreatment/rateFraction/einvoiceTaxCode` của Product — chỉ có `taxCategory` (Accounting) tùy chọn. `TaxQuoteLineResult` trả `taxCategory, taxRateCode, vatRate (fraction), taxableBase, vatAmount, nonTaxableAmount, outsideScopeAmount, ruleId, ruleVersion, legalReference, roundingEvidence`.
- Cách nối chốt cho 6A-3 (contract, chưa code ở 6A-1a):
  1. Cart/checkout lấy `vatClassificationCode` từ Product summary theo `(merchantId, productId)`; resolve batch qua `VatClassificationApi.findSummariesByCodes` khi tính giỏ, và `lockAndValidateActiveVat` tại Freeze trong cùng transaction ghi.
  2. Mở rộng `TaxQuoteLineRequest` tại module Accounting sở hữu thêm `vatClassificationCode, vatTaxTreatment, vatRatePercent, vatRateFraction, vatEinvoiceTaxCode` (additive, nullable cho caller cũ) để Tax Core đối chiếu phân loại Product với rule của Chuỗi thay vì suy từ `taxCategory`. Nếu Accounting chứng minh không cần field nào thì ghi rõ trong checkpoint 6A-3 trước khi bỏ.
  3. Snapshot OrderItem ghi đồng thời hai lớp: lớp phân loại Product (`vat_classification_code, vat_tax_treatment, vat_rate_percent, vat_einvoice_tax_code` — cột mới `V5_149`) và lớp kết quả Tax Core (`vat_rate` = fraction, `taxable_base`, `vat_amount`, `tax_category`, `tax_rate_code`, `tax_rule_id/version`, `legal_reference`, `rounding_evidence` — cột hiện hữu). Đổi cấu hình VAT sau bán không đổi snapshot.
  4. DB CHECK snapshot VAT: hoặc cả nhóm phân loại NULL (đơn cũ), hoặc `TAXABLE` + ratePercent NOT NULL, hoặc `EXEMPT/NOT_DECLARED` + ratePercent NULL. `vat_einvoice_tax_code` được phép NULL trong nhóm có snapshot.
  5. Trả hàng (6A-5) hoàn VAT theo snapshot gốc + trần tích lũy, không resolve lại phân loại hiện tại.

## 5. Thứ tự khóa và đường checkout (ghi cứng cho 6A-4)

- Freeze áp dụng thứ tự khóa toàn cục: Product/UOM/VAT `FOR SHARE` (VAT qua `lockAndValidateActiveVat`) → Promotion claim tăng dần `promotionId` → Inventory balance/lot tăng dần `(storeId, productId, lotId)`. Checkout là confirm/fulfill trên reservation/claim đã giữ, TTL 15 phút, có Unfreeze idempotent.
- Availability chỉ đọc, lọc reservation quá `expires_at`, không `UPDATE`/`FOR SHARE` trong read-only transaction; scheduled job 1–2 phút/lần expire + release idempotent (6A-2).
- Checkout thẳng `POST /api/v1/orders`: giữ tạm đến hết 6B-1; 6A-4 đưa về cùng lõi khóa/giá/khuyến mãi/tồn, không hai logic song song; sau 6B-1 khóa/thu hẹp.
- Đơn `COMPLETED` không Void; hủy sau hoàn tất đi Trả hàng toàn phần + Hoàn tiền (6A-5).

## 6. Cổng 6A-1a → 6A-1b

Owner chạy tuần tự, dừng khi đỏ:

```bash
git fetch origin
git checkout muse/order-pos-inventory-dot6
git pull --ff-only
cd PosAdvance/posadvance-platform
mvn test-compile -fae
# restart Core: Flyway chạy V5_149 trên DB QA, đọc NOTICE
# kỳ vọng: NOTICE đếm dòng snapshot NULL từng bảng (lịch sử), không lỗi CHECK/type
```

- Xanh mới sang **6A-1b**: entity/DTO/mapper cho cột snapshot + `order_payment_allocations`, test mapping; cổng test-compile + restart Core đọc NOTICE lại.
- Đỏ ở migration: gửi nguyên văn lỗi + NOTICE trước đó, không Flyway repair, không sửa `V5_149` đã áp thành công; vá bằng migration mới phối hợp số.
- Chưa sang 6A-2 khi 6A-1a/6A-1b chưa xanh cổng và chưa đọc NOTICE trên DB QA.

**Tồn dư precision ghi nhận khi rà 6A-1a:** `OrderLotAllocation.allocated_qty` và `StockLot.initial_qty` còn `numeric(15,4)`, ngoài phạm vi nâng precision Owner đã duyệt cho `LotBalance` ở cổng Giai đoạn 0. 6A-1a không tự mở rộng; trình Owner ở cổng 6A-1b/6A-6 trước khi sửa, kèm kiểm tra `InventoryHoldService.normalize` đang chặn phần nguyên > 15 chữ số (6A-2).
