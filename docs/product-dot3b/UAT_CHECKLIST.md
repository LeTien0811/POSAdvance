# Đợt 3B — Hợp nhất Product một bảng, đa đơn vị Mức 2, StoreSetting & Media: kiểm chứng và UAT

Trạng thái: **IMPLEMENTED_UNVERIFIED**. Muse-side Maven/Angular/PostgreSQL
tests **NOT_RUN** (không có toolchain/DB đích phía Muse); PgTest tự skip
khi thiếu env và skip không phải PASS. Chưa merge/rebase/deploy, chưa DROP
bảng/cột cũ. Chỉ chuyển VERIFIED sau Owner UAT sạch theo checklist này.

## Nền, migration và các commit

Nhánh `muse/system-roles-catalogue`, nền trước Đợt 3B `4614871`
(migration tới `V5_142`, Đợt 3A).

- Commit 1 `8b115792ca6018780328fabc7a1d184df6d09524` — migration
  **V5_143** hợp nhất một bảng `products` (`initial_product` BOOLEAN qua
  cột tạm `initial_product_flag`, `template_code`, `base_uom_code`,
  `vat_classification_code`, `image_url`, `business_activity_code`),
  backfill `merchant_product_assignment.source_product_id`/SKU, dòng base
  upsert, store setting chuẩn hóa khóa varchar + bốn trường vận hành,
  `product_change_audit`, grant `STORE_PRODUCT_OVERRIDE`, gỡ FK
  `unit_code`/`selling_unit_code`, CHECK/partial unique chỉ phần dữ liệu
  sạch (bẩn thì NOTICE + dừng phần ràng buộc, không tự sửa).
- Commit 2a `0dfb815792ed731ec3ab6893b87b6e18bcb61c9b` — Query API
  (`findSummariesByIds`, `findPosSellableByScanCode`,
  `searchStoreSellableCatalog`, `validateProductUomForTransaction`,
  `countProductDependencies`), dependency Category/UOM/VAT một nguồn,
  API giao dịch EXISTS inventory/order, migration **V5_144** index POS/
  giao dịch, mở khóa `merchant_units`, mã UOM tối đa 32 ký tự.
- Commit 2b `ed6d1f9bb9b8ba46261603293bf39dcac8dbfbbe` — Backend System
  Product `/api/v1/system/products` (mẫu `SYS_`, Category SYSTEM, UOM/VAT/
  kind tùy chọn, Media SYSTEM, reason + expectedVersion, lượt adopt tổng
  hợp không cascade).
- Commit 2c `8db36705db02bdcc48adb0f12a80b525f9f9a41e` — Backend Customer
  Product (ma trận Hệ Thống/Chuỗi/Điểm Kinh Doanh, tạo/adopt một bước,
  đa đơn vị, store setting bốn trường, bốn mã 409, Media MERCHANT).
- Commit 3 `86472fd937ea1f94dee99666103192355c57049a` — FE System Portal
  `system-products`.
- Commit 4 `b6ca0636e9473e3d437551e4c209a86acd0f64e8` — FE Merchant Portal
  `merchant-products` (danh sách/thư viện mẫu/cài đặt tại Điểm, ba ngữ
  cảnh), gỡ caller endpoint mẫu cũ phía FE.
- Commit 5 — kiểm chứng/tài liệu này (SHA xem HEAD cuối của nhánh sau khi
  push): gỡ endpoint ghi mẫu cũ, bổ sung test mục 8 còn thiếu, UAT
  checklist, cập nhật Notion. Không migration mới; migration đích vẫn
  **V5_143 + V5_144**.

## DEC-PROD-01 và trạng thái hợp nhất hai hệ mẫu

- DEC-PROD-01 (hiệu lực 2026-12-19) thay phần tách bảng
  `product_templates` của DEC-GRAD-07/08: mẫu hệ thống và sản phẩm Chuỗi
  Kinh Doanh dùng chung một bảng `products`, mẫu là
  `initial_product = true` + `template_code` (tạo mới bắt buộc `SYS_` ở
  Service, mã seed cũ grandfather), sản phẩm Chuỗi là
  `initial_product = false` + assignment 1-1
  (`source_product_id` khi adopt, SKU trên assignment, barcode trên dòng
  quy đổi). Chống adopt trùng giữ nguyên; adopt không tự tạo tồn/giao
  dịch/giá.
- Thư viện mẫu chính thức `GET /api/v1/products/templates`, nhận mẫu một
  bước `POST /api/v1/products/adopt`, quản trị mẫu
  `/api/v1/system/products`.
- **Caller cũ đã gỡ (Commit 5):** endpoint ghi
  `POST /api/v1/product-templates/{templateId}/adopt` đã gỡ sau audit:
  FE Merchant Portal không còn caller (trang chính dùng
  `/products/templates` + `/products/adopt`, spec khóa không chứa đường
  cũ; `product-template.service.ts` đã chuyển sang contract mới và không
  còn import nào), test caller đã cập nhật. Component cũ
  (`product-adopt-modal`, `template-library-modal`, `product-add/edit-
  modal`, `product-card`, `product-onboarding-modal`,
  `product-unit-conversion-panel`) và wrapper trang cũ
  (`product-list`/`product-templates`/`store-selling`) không còn route/
  import dùng thật, chỉ còn alias/spec; xóa vật lý ở commit dọn (snapshot
  push không xóa file được).
- **Đường đọc tương thích còn giữ:** `GET /api/v1/product-templates` chỉ
  đọc, đã chuyển nguồn sang một bảng `products`
  (`initial_product = true`, ACTIVE, Category qua assignment canonical)
  để không trả mẫu stale từ bảng cũ; `status` trả `ACTIVE` (thay
  `PUBLISHED`), `defaultTaxProfileCode = null`. Gỡ hẳn cùng DROP
  `product_templates`/`product_template_adoptions`/cột cũ (`unit_code`,
  `vat_classification`, `sku`, `barcode` trên `products`) ở commit dọn
  cuối sau Owner UAT sạch + audit caller bằng grep + query DB (quyết
  định 7). Đợt 3B **không DROP** các bảng/cột này.

## API giao dịch và index POS

- `InventoryTransactionQueryApi` + `OrderTransactionQueryApi`:
  `hasAnyTransactionForProduct(merchantId, productId)` và
  `hasAnyTransactionForProductUom(merchantId, productId, uomCode)`,
  EXISTS có index, dòng lịch sử thiếu `uom_code` fallback product-level
  (fail-closed). Dùng khóa đổi base/kind/`conversion_rate` sau giao dịch
  (409), ngưng dòng base luôn chặn.
- Index POS (V5_143 + V5_144): `idx_puc_merchant_barcode`
  `(merchant_id, lower(barcode)) WHERE status='ACTIVE'`,
  `idx_puc_product_status`, `idx_mpa_merchant_lower_sku`,
  `idx_store_setting_merchant_store_display`, index dependency
  UOM/VAT, `idx_order_items_product_selling_unit`,
  `idx_orders_merchant_id`, `idx_order_items_unit_conversion`,
  `idx_inventory_movements_merchant_product`,
  `idx_inventory_balances_merchant_product`. Quét barcode đơn vị phụ trả
  đúng đơn vị/hệ số; chưa cấu hình giá trả `PRICE_NOT_CONFIGURED`, không
  phải giá 0; giá 0 đã cấu hình vẫn là đã cấu hình.

## Kiểm chứng đã bổ sung (mục 8 kế hoạch)

Có sẵn từ Commit 1–4: migration/backfill PgTest, Query/POS/dependency,
System CRUD/permission, Customer ma trận/adopt trùng/SKU/SERVICE/hệ số
< 1/expectedVersion, FE spec hai portal. Commit 5 bổ sung:
adopt race lúc flush 409 `PRODUCT_ALREADY_ADOPTED` không 500; mẫu thiếu
UOM/VAT/kind bắt khai đủ; media ATTACH lỗi không ghi Product (lỗi lan
truyền ra biên `@Transactional` để rollback) và adopt KEEP kế thừa ảnh
không attach lại media SYSTEM; hệ số thập phân khi base không thập phân
400; barcode trùng 409 trước khi khóa; bật `selling_enabled` cho sản
phẩm INACTIVE tại Điểm 409; đường đọc mẫu cũ một bảng + endpoint ghi cũ
đã gỡ (reflection contract); PgTest giữ bảng/cột cũ + index V5_144 +
invariant tối đa một mặc định bán/nhập. Rollback DB thật, race đồng thời
thật và CHECK trên dữ liệu thật chỉ xác nhận được trên PostgreSQL QA của
Owner (PgTest + UAT dưới đây), phía Muse là NOT_RUN.

## Checklist UAT Owner (tuần tự, RAM thấp)

1. Sao lưu DB QA, pull đúng HEAD báo cáo, restart Core chạy migration
   **V5_143 rồi V5_144**, đọc NOTICE/log backfill: số mẫu chuyển/khử
   trùng/bỏ qua, dữ liệu bẩn nếu có (SKU/barcode trùng, unit/vat lạ,
   assignment mồ côi, hệ số < 1 — phần ràng buộc tương ứng bị dừng kèm số
   lượng, không tự sửa; báo lại số lượng trước khi đặt ràng buộc);
   kiểm tra grant `STORE_PRODUCT_OVERRIDE` ACTIVE cho `GROUP_OWNER`/
   `V2_MERCHANT_OWNER`.
2. System Portal: tạo mẫu `SYS_` thiếu UOM/VAT vẫn lưu được, bổ sung dần
   UOM/VAT/kind, sửa metadata (mã bất biến), upload/gỡ ảnh mẫu, ngưng mẫu
   còn lượt adopt — bản sao Chuỗi Kinh Doanh vẫn bán bình thường, không
   409 vì lượt adopt.
3. Merchant Portal cấp Chuỗi Kinh Doanh: adopt mẫu một bước khai đủ
   trường thiếu + SKU, thử adopt lại cùng mẫu bị 409
   `PRODUCT_ALREADY_ADOPTED`; tạo sản phẩm mới kèm ảnh upload; thêm đơn
   vị phụ (Thùng = 24 Lon) barcode riêng, chọn mặc định bán/nhập, ngưng
   dòng mặc định kèm thay thế; thử hệ số 0.5 bị chặn, hệ số thập phân khi
   base không thập phân bị chặn; sản phẩm SERVICE ẩn đa đơn vị.
4. Cấp Điểm Kinh Doanh: chỉ xem catalog kế thừa, tắt bán/ẩn POS/đổi thứ
   tự/ghi chú cho chính Điểm; chuyển Điểm khác thấy cài đặt độc lập;
   Điểm sửa cài đặt Điểm anh em bị chặn; POS quét barcode Thùng ra đúng
   đơn vị/hệ số, sản phẩm chưa cấu hình giá báo rõ chưa có giá.
5. Cấp Hệ Thống Kinh Doanh: chỉ xem lọc Chuỗi con, mọi nút ghi ẩn/bị
   chặn 403; Chuỗi B đọc/sửa sản phẩm Chuỗi A trả 404; chuyển Chuỗi/Điểm
   không lộ dữ liệu cấp cũ, không kẹt modal, đổi workspace hủy request cũ.
6. Chạy tuần tự từng lệnh, báo lại SHA + migration + kết quả từng lệnh +
   lỗi console/network kèm URL/status nếu có:

```bash
# Backend (trong PosAdvance/posadvance-platform)
mvn -Dtest="*Product*Test,PermissionCatalogueSnapshotTest" test
mvn clean test
# PgTest migration (cần env QA_CORE_DB_USER/QA_CORE_DB_PASSWORD, DB QA local)
mvn -Dtest=ProductOneTableMigrationPgTest test
# Frontend (trong MerchantPosAdvanceUi)
npm run test:system && npm run build:system
npm run test:merchant && npm run build:merchant
# Gateway build nếu chạm route/CSRF
```

## Rủi ro và điểm dừng

- Dữ liệu bẩn làm migration dừng phần NOT NULL/UNIQUE/CHECK liên quan kèm
  NOTICE số lượng: không auto-repair, không gán mặc định bịa cho mẫu;
  Owner xử lý/chốt hướng rồi mới đặt ràng buộc.
- Khử trùng hai hệ mẫu sai bản thắng làm adopt cũ trỏ mẫu khác Category/
  ảnh: đối soát NOTICE số mẫu chuyển/khử trùng với dữ liệu thật, rollback
  bằng bản sao lưu DB nếu lệch.
- Gỡ FK `selling_unit_code`/`unit_code`: validate thay thế bằng
  `lockAndValidateSelectableUom` đúng Chuỗi; race ngưng UOM/Category/VAT
  với tạo Product phải không tạo tham chiếu mới sau ngưng (khóa FOR SHARE).
- Khóa liên module giữ `product_id` toàn đợt, khớp Đợt 4 Pricing
  `(merchant_id, product_id, unit_code)`; contract nào buộc đổi khóa thì
  dừng báo Owner + reviewer.
- Snapshot quyền lệch BE/FE hoặc menu/route guard không khớp
  `@RequirePermission` thì không coi là xong; cross-check phải xanh.
- DROP bảng/cột cũ + xóa component/DTO orphan chỉ ở commit dọn cuối sau
  Owner UAT sạch luồng mới + audit caller sạch; không drop cùng nhịp
  backfill. Không merge/rebase/deploy trước Owner UAT.
