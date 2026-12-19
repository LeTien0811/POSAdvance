# Đợt 4 — Pricing 4 tầng Multi-UOM & pricing-hub: kiểm chứng và UAT

Trạng thái: **IMPLEMENTED_UNVERIFIED**. Muse-side Maven/Angular/PostgreSQL
tests **NOT_RUN** (không có toolchain/DB đích phía Muse); PgTest tự skip
khi thiếu env và skip không phải PASS. Chưa merge/rebase/deploy, chưa DROP
bảng/cột/contract cũ. Chỉ chuyển VERIFIED sau Owner UAT sạch theo checklist
này. **Commit 5 (DROP) chỉ chạy sau Owner UAT sạch và lệnh riêng của
Owner** — tài liệu này không phải lệnh DROP.

## Nền, migration và các commit

Nhánh `muse/pricing-dot4-multi-uom`, nền trước Đợt 4 `5252c15`
(migration tới `V5_144`, Đợt 3B Product).

- Commit 1 `0a63a64517719548cad678257bfa94af5c868320` — migration
  **V5_145** nền giá đa đơn vị: thêm `product_id` canonical + `unit_code`
  cho ba bảng giá tenant (`merchant_product_base_prices`,
  `store_product_base_prices`, `scheduled_product_pricings`), gỡ UNIQUE cũ
  không có `unit_code` và tạo UNIQUE mới có `unit_code`
  (`uq_merchant_base_price_unit`, `uq_store_base_price_unit`) **trước**
  backfill/hấp thụ `product_selling_unit_prices` (Mục 12.2), backfill đơn
  vị cơ sở, hấp thụ giá đơn vị bán ACTIVE (cấp Chuỗi vào merchant base,
  cấp Điểm vào store base; trùng khóa cùng tiền hợp nhất, khác tiền dừng
  hấp thụ dòng đó + NOTICE, không ghi đè), chuẩn hóa lịch `PUBLISHED` →
  `ACTIVE`, cột TIMESTAMPTZ song song `starts_at_tz/ends_at_tz` backfill
  `AT TIME ZONE 'Asia/Ho_Chi_Minh'`, CHECK giá `>= 0`/khoảng lịch/trạng
  thái và NOT NULL theo dirty-data gate (bẩn thì NOTICE + bỏ qua ràng buộc
  liên quan, không auto-repair), exclusion chống chồng lịch ACTIVE hai
  scope bằng `btree_gist` (không có extension/dữ liệu chồng thì NOTICE
  SKIPPED, chỉ advisory lock + kiểm tra ứng dụng), `pricing_change_audit`
  append-only, seed `PRICING_MANAGE` (scope MERCHANT, REDELEGABLE, mở rộng
  `PRICING_READ`) cấp `GROUP_OWNER` + `V2_MERCHANT_OWNER`, legacy
  `PRICE_CATALOG/PRICE_MANAGEMENT/PRICE_SCHEDULING` chạy song song.
- Commit 2a `2e6f9bb72f9ecb841e07eb410ce756db9b26e979` —
  `PricingQueryApi` (`resolveEffectivePrices`,
  `resolveStoreProductPriceMatrix`, `resolveEffectivePricesForStores` kèm
  tầng Chuỗi `storeId = null` cho Đợt 5 đối chiếu trần 50%), giải giá đúng
  **4 tầng** `STORE_SCHEDULED > STORE_BASE > MERCHANT_SCHEDULED >
  MERCHANT_BASE > PRICE_NOT_CONFIGURED` (ADR-PRICING-004, không fallback
  System base), nửa mở `[startsAt, endsAt)`, zero N+1/guard rỗng, nối POS
  quét mã + catalog Điểm + checkout/Order/frozen/promotion boundary một
  nguồn giá; migration **V5_146** đối soát canonical tz vs cột cũ (chỉ
  NOTICE lệch), gate NOT NULL `starts_at_tz/ends_at_tz` + CHECK khoảng tz
  + NOT NULL `product_id/unit_code` từng bảng khi dữ liệu sạch.
- Commit 2b `8948c98c1a0daf630f75de13184772d2302b279e` — Backend Pricing
  APIs theo WorkingContext: bảng giá theo cặp (sản phẩm, đơn vị) lọc trước
  phân trang, `NOT_CONFIGURED` phân trang phía DB qua Product owning API
  (không load toàn bộ danh mục, không JOIN cross-schema), ma trận Hệ
  Thống chỉ xem lọc Chuỗi con/ghi 403, Chuỗi quản trị mình + Điểm thuộc
  mình/anh em 404, Điểm chỉ đọc/ghi 403; ghi base Chuỗi/Điểm, lịch
  DRAFT/ACTIVE, activate/cancel/early-stop/sửa lịch chưa chạy, bulk items
  tối đa 100 nguyên tử (sort `store_id` nullsFirst → product → unit,
  trùng cặp 400 `DUPLICATE_BULK_KEY`, khóa Product FOR SHARE trước
  advisory lock `pg_advisory_xact_lock(PRICING_NS, hashtext(scopeKey))`),
  expectedVersion thiếu 400/lệch 409, overlap 409
  `PRICE_SCHEDULE_OVERLAP` kèm khoảng (kể cả flush exclusion), EARLY_STOP
  đúng biên Mục 12.3, EXPIRED hiển thị tính động không cron, audit cùng
  transaction, `upsertSellingUnitPrice` chuyển sang một nguồn base.
- Commit 3 `dcbb813e0a9309ab00d31e46bf533f935e86f5c2` — FE Merchant
  Portal `pricing-hub` đa đơn vị: tách `.html/.css/.page.ts/.api.ts/
  .routes.ts/.spec.ts` (spec Vitest trong feature), dòng sản phẩm + đơn vị,
  giá hiệu lực/"Chưa cấu hình giá" phân biệt giá 0, badge tầng thắng trong
  4 tầng, lịch sắp tới, modal cấu hình/hẹn lịch, lịch sử audit theo cặp,
  bulk items, guard Subject + switchMap/một computed context/
  `WORKSPACE_CONTEXT_TARGET`, thuật ngữ Hệ Thống/Chuỗi/Điểm Kinh Doanh,
  trạng thái chữ xanh/đỏ. Giới hạn đã ghi: `pricing-hub.page.scss` cũ còn
  orphan (snapshot push không xóa file), audit hiển thị 50 dòng gần nhất.
- Commit 4 — kiểm chứng/tài liệu này (SHA xem HEAD cuối của nhánh sau khi
  push): rà Mục 8, bổ sung test còn thiếu, static quality gate, sửa defect
  fixable (xem dưới), UAT checklist, cập nhật Notion gọi thống nhất 4
  tầng. Không migration mới; migration đích vẫn **V5_145 + V5_146**.

## Caller cũ còn lại — chưa DROP (expand-contract)

Audit tại HEAD Commit 3 `dcbb813`:

- `product_selling_unit_prices`: đường ghi đã gỡ ở Commit 2b
  (`upsertSellingUnitPrice` ghi qua `PricingBasePriceCommandApi` một nguồn
  merchant/store base). Còn hai hàm **đọc đối soát** trong
  `UnitOfMeasureStore.findEffectiveSellingUnitPrice` /
  `findEffectiveSellingUnitPricesBatch` (comment ghi rõ chỉ đối soát dữ
  liệu cũ, không caller bán hàng trong phạm vi đã rà). Bảng **chưa DROP**.
- `system_product_base_prices`: không tham gia giải giá bán (4 tầng,
  ADR-PRICING-004). Còn CRUD giá mẫu hệ thống trong `BasePriceService`
  (`setSystemBasePrice/getSystemBasePrice/getSystemBasePrices`) +
  `BasePriceController` và entity/repository tương ứng. Commit 4 gỡ hàm
  chết giải giá System base trong `PriceCalculationService` (không caller)
  để không còn đường fallback tiềm ẩn; field/repository còn lại chỉ phục
  vụ CRUD giá mẫu. Bảng **chưa DROP**.
- `PricingFacade` cũ: contract chuyển đổi còn tồn tại cùng
  `PriceCalculationApi` mà Order/checkout đang dùng qua
  `PriceCalculationService` (frozen/promotion boundary giữ nguyên hành
  vi). Chưa gỡ; chỉ gỡ ở Commit 5 khi audit chứng minh hết caller.
- Cột thời gian cũ `starts_at/ends_at` (LocalDateTime) còn song song với
  `starts_at_tz/ends_at_tz`, entity đồng bộ hai chiều; gỡ ở Commit 5.

**Cổng Commit 5:** chỉ sau Owner UAT sạch toàn chuỗi dưới đây + lệnh riêng
của Owner mới DROP `product_selling_unit_prices`,
`system_product_base_prices` (nếu audit lúc đó sạch caller), cột thời gian
cũ và contract `PricingFacade` hết caller. Chưa UAT sạch thì không chạy.

## Static quality gate Commit 4 (kết quả rà tại HEAD Commit 3)

- `PUBLISHED` lịch giá: không còn sót trong code lịch (chỉ comment chuẩn
  hóa ở FE interface + migration V5_145 `PUBLISHED` → `ACTIVE`); không
  đụng Promotion.
- Thuật ngữ UI pricing-hub: `GROUP/MERCHANT/STORE` chỉ là giá trị nội bộ
  (option value, type, payload); nhãn hiển thị là Hệ Thống/Chuỗi/Điểm
  Kinh Doanh.
- JOIN Promotion vào Pricing: không có; Promotion áp sau giá gốc qua
  `PromotionSelection` ở `PriceCalculationService`, `PricingQueryApi`
  không JOIN bảng Promotion.
- Tiền: `BigDecimal`/`numeric(19,4)`; không `double/float` cho giá trong
  module Price (chỉ comment khẳng định). FE hiển thị số qua format tiền tệ.
- Guard `IN` rỗng: `PricingQueryApi` guard keys/storeIds rỗng/null trả
  Map rỗng không query; repository `IN :productIds/:unitCodes/:storeIds`
  chỉ được gọi sau guard.
- Spec FE đặt đúng vị trí trong feature pricing-hub.
- Permission snapshot BE/FE (`permission-catalogue.json` hai phía) khớp
  nhau, có `PRICING_MANAGE/PRICING_READ` song song legacy `PRICE_*`;
  menu/route guard khớp mã đọc Backend.
- Migration V5_145/V5_146: thứ tự gỡ UNIQUE cũ → tạo UNIQUE mới có
  `unit_code` → backfill/hấp thụ; gate dirty-data/NOTICE; exclusion hai
  scope; V5_146 chỉ đối soát + gate NOT NULL/CHECK, không ghi đè dữ liệu.
- Defect fixable đã sửa trong Commit 4: gỡ hàm chết giải giá System base
  trong `PriceCalculationService` (không caller, tránh hiểu nhầm còn
  fallback tầng 5). Không đổi hành vi bán hàng, không đổi constructor.

## Kiểm chứng đã bổ sung (Mục 8 kế hoạch)

Có sẵn từ Commit 1–3: 4 tầng thắng/thua từng nấc, nửa mở + liền kề ở JPQL,
Lon có giá/Thùng `PRICE_NOT_CONFIGURED`/giá 0, guard rỗng, ForStores kèm
tầng Chuỗi + số query cố định, ma trận đơn vị, canonical thắng legacy,
entity đồng bộ tz, ma trận WorkingContext/403/404, expectedVersion
400/409, EXPIRED tính động, bulk duplicate/nullsFirst, NOT_CONFIGURED
phân trang đúng total, Hệ Thống chưa chọn Chuỗi con rỗng/anh em 404,
EARLY_STOP đang chạy/chưa chạy + audit, activate overlap 409 kèm khoảng,
lịch anh em 404, upsert một nguồn, PgTest V5_145 (cột/UNIQUE/tz/hấp thụ/
audit/grant), Promotion regression, FE spec (context target, payload
expectedVersion, overlap giữ input, giá 0 vs chưa cấu hình, bulk duplicate,
NOT_CONFIGURED paging, lazy chống đúp, Hệ Thống/Điểm không nút ghi,
keepNotice, đổi workspace đóng modal/hủy stale).

Commit 4 bổ sung:

- `PricingDot4Commit4VerificationTest` (unit/mock): cả 4 tầng trống →
  `PRICE_NOT_CONFIGURED` và engine không giữ repository System base (không
  fallback); lô 50 khóa đúng một query mỗi tầng (zero N+1) + guard null
  ForStores; biên nửa mở `isRunning` tại `startsAt/endsAt`, lịch liền kề,
  EXPIRED tại đúng `endsAt`; bulk >100 `BULK_LIMIT_EXCEEDED`, rỗng, giá
  âm chặn trước ghi, cùng cặp cấp Chuỗi + cấp Điểm không trùng, hai lô
  ngược thứ tự khóa cùng thứ tự xác định (chống deadlock AB–BA); flush
  exclusion/unique map 409 `PRICE_SCHEDULE_OVERLAP/PRICE_DUPLICATE_KEY`
  không 500; expectedVersion tạo mới; lịch đang chạy sửa giá tại chỗ 409
  `PRICE_SCHEDULE_RUNNING` và giá gốc không đổi; tạo DRAFT chồng lịch
  ACTIVE được phép (không kiểm tra overlap, chỉ activate mới 409); Order
  frozen giữ giá gốc snapshot, giá 0 frozen hợp lệ, nguồn `SYSTEM_BASE`
  bị từ chối 409.
- `PricingMultiUomMigrationPgTest` bổ sung (PgTest self-skip khi thiếu
  env/DB, skip không phải PASS): Flyway ghi nhận V5_145 + V5_146 thành
  công; exclusion hai scope hoặc không có (SKIPPED có NOTICE) chứ không
  nửa vời một constraint; không lịch ACTIVE chồng nhau cùng scope (nửa
  mở, liền kề không tính chồng); không giá âm; đối soát hấp thụ cùng
  tiền khớp currency; bảng cũ `product_selling_unit_prices` +
  `system_product_base_prices` còn tồn tại (chưa DROP); không trùng khóa
  đích đa đơn vị.
- FE spec pricing-hub bổ sung: Hệ Thống đã chọn Chuỗi con vẫn chỉ đọc
  (nạp bảng giá theo `merchantId` Chuỗi con, không editor/bulk/nút ghi).

Chưa xác nhận được phía Muse (NOT_RUN): race đồng thời thật hai request
tạo/kích hoạt lịch, deadlock bulk hai lô giao nhau trên PostgreSQL thật,
EXPLAIN index trên dữ liệu đủ lớn, rollback bulk toàn lô trên DB thật,
backfill/NOTICE trên dữ liệu QA thật của Owner. Các mục này chỉ kết luận
sau khi Owner chạy lệnh dưới + UAT.

## Checklist UAT Owner (tuần tự, RAM thấp)

Chạy tuần tự từng bước, không build/test song song. Ghi lại NOTICE/log và
kết quả từng bước; bước nào đỏ thì dừng, báo SHA + log, không tự sửa dữ
liệu thật.

1. **Sao lưu DB QA** trước khi pull/restart (bản sao khôi phục được), ghi
   thời điểm sao lưu.
2. Pull đúng HEAD Commit 4 được báo cáo trên nhánh
   `muse/pricing-dot4-multi-uom`, xác nhận HEAD khớp SHA báo cáo.
3. Restart Core để Flyway áp **V5_145 rồi V5_146**; đọc toàn bộ NOTICE:
   `product_id`/`unit_code` chưa ánh xạ, xung đột hấp thụ khác số tiền,
   lịch chồng/`ends_at <= starts_at`, giá âm, `btree_gist` unavailable/
   exclusion SKIPPED, NOT NULL/CHECK SKIPPED, lệch tz canonical vs cột cũ.
   NOTICE > 0 ở nhóm bẩn: dừng UAT phần liên quan, báo số lượng, chờ xử lý
   dữ liệu — không auto-repair, không gán đơn vị cơ sở cho giá đơn vị phụ.
4. Test chọn lọc Backend (tuần tự):

   ```bash
   mvn -Dtest=PricingQueryApiImplTest,PricingWorkingContextApiTest,PriceGroupOwnerAccessTest,PricingDot4Commit4VerificationTest,PricingPromotionRegressionTest,PricingUnitResolverTest test
   ```

5. PgTest migration (đặt env QA local, không mở cổng DB ra ngoài; thiếu
   env thì test tự skip và skip không phải PASS):

   ```bash
   QA_CORE_DB_USER=<user-qa> QA_CORE_DB_PASSWORD=<mat-khau-qa> mvn -Dtest=PricingMultiUomMigrationPgTest test
   ```

6. Full Backend test:

   ```bash
   mvn clean test
   ```

7. FE Merchant Portal:

   ```bash
   npm run test:merchant
   ```

   (theo script hiện hữu của repo; nếu tên script khác, chạy script test
   Merchant Portal tương đương và ghi lại lệnh đã chạy.)

8. **UAT Mục 9 kế hoạch** trên UI + POS:
   - Chuỗi đặt giá base Lon, để Thùng trống: POS bán Lon đúng giá, Thùng
     báo chưa cấu hình giá, không tự suy giá theo hệ số, không giá 0.
   - Giá riêng một Điểm + lịch hẹn giá Điểm: trong khung lịch ăn giá lịch
     Điểm, hết lịch rơi về giá base Điểm, Điểm khác vẫn giá Chuỗi; badge
     tầng thắng đúng từng thời điểm.
   - Hai lịch chồng nhau: lịch thứ hai bị chặn 409 hiện rõ khoảng đụng,
     giữ dữ liệu đang nhập; lịch liền kề `[T1,T2)` + `[T2,T3)` tạo được.
   - Lịch đang chạy: không sửa giá/`starts_at` tại chỗ; dừng sớm xong giá
     rơi về tầng dưới ngay; lịch chưa bắt đầu dừng sớm/hủy không lỗi,
     không vỡ khoảng thời gian.
   - Giá 0 hàng tặng bán được, hiển thị 0 đã cấu hình, phân biệt sản phẩm
     chưa cấu hình giá.
   - Hệ Thống (kể cả đã chọn Chuỗi con) và Điểm chỉ xem, không nút ghi;
     Chuỗi khác không thấy giá của mình (404/403 đúng ma trận).
   - Giá đơn vị bán cũ trước Đợt 4 vẫn đúng sau nâng cấp; đơn hàng cũ giữ
     nguyên giá snapshot; giỏ frozen không đổi giá khi giá thay đổi sau
     freeze, Promotion vẫn áp sau giá gốc.
   - Bulk nhiều sản phẩm/đơn vị trộn cấp Chuỗi + Điểm: thành công toàn lô
     hoặc báo rõ cặp lỗi, không cập nhật nửa vời; trùng cặp trong lô bị
     chặn rõ; lô >100 bị chặn.
   - DRAFT chồng lịch tạo được, kích hoạt chồng bị 409; lịch hết hạn hiển
     thị EXPIRED không cần thao tác nền.
9. **UAT chuỗi liên đợt** Category → Media → UOM/VAT → Product → Pricing:
   tạo/kiểm tra Danh mục → ảnh sản phẩm → đơn vị cơ sở + đơn vị phụ/VAT →
   sản phẩm đa đơn vị (Lon/Thùng, barcode từng đơn vị) → đặt giá từng đơn
   vị ở pricing-hub → POS quét barcode Lon/Thùng ra đúng đơn vị + giá →
   bán thử, kiểm tra hóa đơn snapshot giá/đơn vị/VAT. Đứt ở khâu nào ghi
   rõ khâu đó, không kết luận Pricing sạch khi khâu trước chưa sạch.
10. Đối soát sau UAT: số dòng/tổng giá trị hấp thụ
    `product_selling_unit_prices` trước/sau, mẫu lịch cũ đúng giờ
    Asia/Ho_Chi_Minh (không lệch 7 tiếng), audit `pricing_change_audit`
    có đủ CREATE/UPDATE/ACTIVATE/CANCEL/EARLY_STOP/BULK theo cặp.

## Rủi ro và điểm dừng

- **Dữ liệu bẩn (dirty data):** giá không ánh xạ `product_id/unit_code`,
  xung đột hấp thụ khác số tiền, lịch ACTIVE chồng nhau, khoảng lịch sai,
  giá âm: migration dừng ràng buộc/hấp thụ liên quan + NOTICE, Owner xử lý
  dữ liệu rồi mới kết luận; không tự bịa/xóa dữ liệu thật.
- **`btree_gist`:** DB đích không cho extension thì exclusion SKIPPED,
  chống chồng lịch chỉ còn advisory lock + kiểm tra ứng dụng; ghi rõ giới
  hạn này trong kết quả UAT, không tuyên bố exclusion đã có. Kiểm tra
  NOTICE V5_145 và PgTest exclusion ở bước 3/5.
- **Actor Hệ Thống xuống Chuỗi:** Hệ Thống chỉ xem lọc Chuỗi con, ghi
  403; muốn chỉnh giá phải chuyển ngữ cảnh Chuỗi Kinh Doanh đủ
  `PRICING_MANAGE` (song song legacy qua UAT). Nếu actor Hệ Thống ghi được
  giá Chuỗi con là lỗi phân quyền, dừng UAT và báo.
- **FE expectedVersion:** mọi sửa/activate/cancel/early-stop/bulk mang
  expectedVersion; hai tab sửa cùng bản ghi thì tab sau 409 và giữ dữ liệu
  nhập, tải lại lấy version mới. Thiếu expectedVersion 400 là đúng thiết
  kế, không bỏ qua để "cho chạy".
- **Gateway/WorkingContext:** route/CSRF/header cho `/api/v1/pricing/**`
  và đường giá hiện hữu nằm ngoài repo; UAT runtime cả hai portal, lỗi
  403 bất thường kiểm tra header ngữ cảnh trước khi kết luận Backend sai.
- **Commit 5 DROP:** chỉ sau Owner UAT sạch + lệnh riêng. Trước đó không
  DROP `product_selling_unit_prices`, `system_product_base_prices`, cột
  thời gian cũ, contract `PricingFacade` cũ, legacy `PRICE_*`.
