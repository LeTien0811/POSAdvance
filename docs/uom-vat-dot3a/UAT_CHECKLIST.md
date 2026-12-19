# Đợt 3A — UOM 2 lớp & VAT Classification động: kiểm chứng và UAT

Trạng thái: **IMPLEMENTED_UNVERIFIED**. Muse-side Maven/Angular/PostgreSQL
tests **NOT_RUN** (không có môi trường build/DB đích phía Muse); PgTest tự
skip khi thiếu env và skip không phải PASS. Chưa merge/rebase/deploy.

## Nền và các commit

- Pre-flight: remote HEAD đúng `f34ffbf2282c0799cfc164effdbae3ef223209a0`,
  migration tới `V5_141`, nên migration mới là **V5_142**.
- Commit 1 `809b5f9711cd60a56d6357f0ca4dc6eb820d2cd9` — nền DB V5_142
  (`merchant_units`, `vat_classifications`, audit append-only, seed 6 mã
  quyền), entity/repository, catalogue quyền BE+FE.
- Commit 2a `b619d188cdba24afa76755f951aed897d72889a3` — Backend UOM hai
  lớp, bỏ header ngữ cảnh cũ, WorkingContext, `GET /api/v1/units/manage`.
- Commit 2b `40f01b9bd60500f72eae54c76c3df79ca5c70658` — Backend VAT
  Classification động, DTO có `hasDependencies`/`effectiveFromEditable`.
- Commit 3 `ddb8c865a220f8f3878263f9e6608460993a1d8e` — FE System Portal:
  trang đơn vị hệ thống tách file + trang Phân loại thuế GTGT.
- Commit 4 `3deb517f9f7fd53695fe133dd7b5c58bd8025566` — FE Merchant
  Portal trang `uom-list` hai tab, menu/route guard khớp quyền Backend.
- Commit 5 — tài liệu kiểm chứng/UAT này (SHA xem HEAD cuối của nhánh
  `muse/system-roles-catalogue`).

## Hai điểm khớp nối của Owner

1. `GET /api/v1/units/manage` Backend `@RequirePermission` đọc:
   `UOM_READ, UOM_MANAGE, PRODUCT_CATALOG, PRODUCT_MANAGEMENT,
   POS_OPERATION, PRICE_CATALOG`. Menu `dashboard.navigation.ts` và route
   guard/policy FE `uom-list` dùng đúng danh sách này (anyOf, contexts
   ALL); hằng `UOM_READ_PERMISSIONS` trong `uom-list.api.ts` + spec khóa
   danh sách.
2. DTO VAT System trả `hasDependencies` và `effectiveFromEditable`
   (= chưa có phụ thuộc). Modal sửa VAT khóa ô `effectiveFrom` theo cờ
   này và hiển thị chú thích: "Mã, loại thuế và thuế suất bất biến sau
   khi tạo; nếu chính sách đổi thuế suất hãy tạo mã mới".

## Quyết định đã khóa được thực thi

- Lớp Merchant Hướng A: `units_of_measure` cho SYSTEM, `merchant_units`
  riêng, Query API hợp nhất (`findSummariesByCodes(merchantId, codes)` +
  overload SYSTEM-only, `findActiveSelectableUomsForMerchant`,
  `lockAndValidateSelectableUom` FOR SHARE). Không bảng `uoms` UUID.
- Namespace: grandfather 22 mã seed SYSTEM; mã SYSTEM mới bắt buộc
  `SYS_`; mã Merchant cấm `SYS_` và cấm trùng mọi mã SYSTEM hiện hữu
  không phân biệt hoa/thường; mã mới tối đa 24 ký tự tới Đợt 3B.
- VAT `code`/`tax_treatment`/`rate_percent` bất biến; gia hạn bằng
  `effective_to`; `effective_from` sửa được khi chưa phụ thuộc; cửa sổ
  hiệu lực đóng hai đầu theo `Asia/Ho_Chi_Minh`; summaries không lọc để
  giữ lịch sử; EXEMPT/NOT_DECLARED `rate_percent IS NULL` bắt buộc;
  `einvoice_tax_code` seed NULL; seed `VAT_0/5/8/10` (legacy
  `RATE_0/5/8/10`), `KCT`, `KKKNT`.
- Quyền `UOM_READ/MANAGE` MERCHANT/REDELEGABLE; `SYSTEM_UOM_*`,
  `SYSTEM_VAT_*` SYSTEM/SYSTEM_ONLY; giữ `SYSTEM_UNIT_MANAGEMENT` song
  song xuyên UAT 3A–3B–4.
- `GET /api/v1/units` giữ contract cũ chỉ SYSTEM ACTIVE (FK
  `product_unit_conversions.selling_unit_code` trỏ
  `units_of_measure(code)`, tới Đợt 3B mới gỡ). Audit FK đầy đủ trỏ
  `units_of_measure(code)` cần xác nhận trên DB thật khi UAT.
- expectedVersion thiếu 400, lệch 409; reason bắt buộc System 1..500,
  tùy chọn Merchant; không hard delete, ACTIVE/INACTIVE; BigDecimal
  thuế suất DECIMAL(5,2) + helper thập phân.

## Dữ liệu bẩn và giới hạn đã biết

- Migration V5_142 audit `products.unit_code` lạ và
  `products.vat_classification` ngoài danh mục bằng `RAISE NOTICE` kèm
  số lượng row/số mã lạ; 3A không đặt ràng buộc lên `products` nên không
  chặn migration và không tự sửa dữ liệu thật. Owner đọc NOTICE khi chạy
  migration trên DB QA và xử lý trước Đợt 3B.
- Scale cột số lượng Inventory/OrderItem chưa audit được phía Muse:
  tăng `decimal_precision` cho phép một chiều tối đa 4 theo kế hoạch;
  Owner xác nhận scale thật ≥ 4 trước khi dùng precision cao, nếu nhỏ
  hơn phải siết lại.
- `countActiveMerchantUomDependencies(merchantId, code)` chưa đếm nhánh
  dòng đơn hàng (OrderItem chưa lưu nguồn Merchant của mã riêng; tránh
  query `order_schema` từ code mới theo module boundary) — Đợt 3B bổ
  sung. `orderItemCount` của đơn vị riêng hiện bằng 0.
- Constructor `UnitOfMeasureService` đổi (bỏ AdminPorts, thêm
  OrganizationBranchApi): test dựng thủ công ngoài snapshot có thể cần
  cập nhật. `UnitDto` thêm trường JSON `source/description/fieldsLocked`.

## Lệnh Owner nghiệm thu local (tuần tự)

1. Sao lưu DB QA trước khi restart Core.
2. Restart Core để chạy migration `V5_142`; đọc NOTICE audit dữ liệu bẩn
   `products.unit_code` / `products.vat_classification` và ghi lại số
   lượng nếu có.
3. Backend (thư mục Maven của Core):
   `mvn -Dtest="*Uom*Test,*Vat*Test,PermissionCatalogueSnapshotTest" test`
   rồi `mvn clean test`.
4. Frontend System Portal: `npm run test:system && npm run build:system`.
5. Frontend Merchant Portal: `npm run test:merchant && npm run build:merchant`.
6. UAT System Portal: đơn vị hệ thống tạo mã `SYS_` (mã không `SYS_` bị
   chặn, mã > 24 ký tự bị chặn), sửa/ngưng kèm reason bắt buộc, ngưng
   còn phụ thuộc hiện breakdown 409; Phân loại thuế GTGT sửa khóa
   mã/loại/thuế suất kèm chú thích bất biến, ô bắt đầu hiệu lực khóa khi
   mã đã có sản phẩm dùng, gia hạn bằng hết hiệu lực.
7. UAT Merchant Portal ba ngữ cảnh: Hệ Thống Kinh Doanh chọn Chuỗi Kinh
   Doanh con xem đơn vị riêng ACTIVE+INACTIVE chỉ đọc; Chuỗi Kinh Doanh
   tạo đơn vị riêng (mã `SYS_` bị chặn, trùng mã hệ thống 409), sửa,
   ngưng/kích hoạt; Điểm Kinh Doanh chỉ xem ACTIVE, không nút ghi. Kiểm
   tra menu Đơn vị tính hiện/ẩn theo từng mã quyền đọc ở mục khớp nối 1.
8. Chỉ merge/deploy sau Owner UAT đạt; báo lại SHA đã UAT.
