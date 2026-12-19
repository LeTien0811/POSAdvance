# Đợt 5 — Promotion Multi-UOM, trần 50%, claim ngân sách: kiểm chứng và UAT

Trạng thái: **IMPLEMENTED_UNVERIFIED**. Muse-side Java/Maven/Angular/
PostgreSQL tests **NOT_RUN** (không có toolchain/DB đích phía Muse);
PgTest tự skip khi thiếu env và skip không phải PASS. Chưa
merge/rebase/deploy. Chỉ chuyển VERIFIED sau Owner UAT sạch theo
checklist này. Đợt 4 Pricing và Đợt 3B Product vẫn
IMPLEMENTED_UNVERIFIED chưa UAT sạch — Promotion đứng trên giá hiệu
lực Đợt 4 nên đứt ở khâu giá thì không kết luận Promotion sạch.

## Nền, migration và các commit

Nhánh `muse/promotion-dot5-multi-uom`, nền Đợt 4 Pricing `3c04e7f`
(migration tới `V5_146`).

- Commit 1 `df940569c9d9aa69811827f45afbfed5a7c44104` — migration
  **V5_147**: `promotion_items.unit_code varchar(32)` backfill đơn vị
  cơ sở + UNIQUE `(promotion_id, merchant_product_id, unit_code)` +
  NOT NULL theo dirty-data gate (dòng không ánh xạ thì NOTICE, không
  auto-repair); `promotions.starts_at_tz/ends_at_tz` TIMESTAMPTZ
  backfill `AT TIME ZONE 'Asia/Ho_Chi_Minh'` + CHECK khoảng;
  `concentrated_program` + `legal_reference` + DB CHECK tập trung
  bắt buộc căn cứ pháp lý; `promotion_change_audit` append-only;
  index engine/list/audit; snapshot OrderItem additive
  `promotion_unit_code/nominal/applied/capped_by_legal_limit/
  concentrated_program`; seed `PROMOTION_MANAGE` (MERCHANT,
  REDELEGABLE) cấp GROUP_OWNER + V2_MERCHANT_OWNER, legacy
  `PROMOTION_*` song song, permission catalogue BE/FE identical.
  NOTICE dữ liệu bẩn STACKING/BUY_X_GET_Y đang PUBLISHED.
- Commit 2a `4a3e5a2381c217dc6d345f1fd7fc761cba0dc137` — engine duy
  nhất `PromotionEvaluationApi.evaluateBatch` theo
  `(productId, unitCode, effectivePrice, quantity)`: comparator toàn
  cục bắc cầu (nhóm PRIORITY thắng BEST_PRICE khi khác policy; trong
  từng policy tie-break phạm vi Điểm > Chuỗi, priority, giảm,
  startsAt, promotionId theo Mục 10.1), trần 50% clamp
  `RoundingMode.DOWN` + `cappedByLegalLimit`, ngân sách cạn lọc
  trước chọn thắng để rớt hạng chương trình kế tiếp (ánh xạ Mục
  10.2 sang `budget_amount/budget_claimed_amount` thật, không có
  `max_claims/claimed_count`), claim nguyên tử hết suất 409
  `PROMOTION_QUOTA_EXCEEDED`, release idempotent
  `(claimId, releaseRef)`, **trả hàng sau hoàn tất không hoàn suất**
  (supersede DEC-08, cần Owner xác nhận ở UAT), batch query cố định,
  empty guard, snapshot vào OrderItem/PriceQuote.
- Commit 2b `0cc3afd419fa0268dba3c315ba160896e64e676e` — Backend API
  WorkingContext trên endpoint hiện hữu
  `/api/v1/catalog/prices/promotions`: Hệ Thống chỉ đọc lọc Chuỗi
  con, Chuỗi quản trị DRAFT/publish/cancel/clone/history, Điểm chỉ
  đọc chương trình áp cho chính Điểm; ghi STACKING/BUY_X_GET_Y 400,
  unit_code tường minh bắt buộc, sửa PUBLISHED 409, cancel reason
  1..500 bắt buộc, publish reason tùy chọn, expectedVersion mọi ghi
  (thiếu 400, lệch 409), Chuỗi anh em 404, publish kiểm trần 50%
  theo giá hiệu lực tại `max(now, starts_at)` toàn phạm vi qua
  PricingQueryApi (`PROMOTION_EFFECTIVE_PRICE_REQUIRED` /
  `PROMOTION_EXCEEDS_LEGAL_CAP`), khóa Product FOR SHARE → advisory
  lock → hàng Promotion, audit cùng transaction, tìm keyword literal
  `locate()` lọc trước phân trang.
- Đồng bộ `a327be6bdb8f46e2d71613913e643d448d728fa2` — sửa NG0101
  Đợt 3B (không phải tính năng Promotion).
- Commit 3 `75a6b691334ee5a05a14527afd8e4930f017aa5d` — FE
  promotion-list tách file chuẩn (route
  `dashboard/products/promotions`, menu Khuyến mãi guard
  PROMOTION_MANAGE/READ/CATALOG), modal tạo/sửa DRAFT chọn sản phẩm
  + đơn vị tường minh, phương thức FIXED_PRICE/PERCENT_OFF/
  AMOUNT_OFF, phạm vi Chuỗi/Điểm, tập trung + legalReference, chặn
  PERCENT_OFF > 50 không tập trung ngay ở form; publish/cancel/
  clone/xóa nháp/chi tiết/lịch sử; guard Subject + switchMap,
  keepNotice, đổi workspace đóng modal/hủy fetch; POS hiển thị
  snapshot khuyến mãi đã chốt trên đơn đúng đơn vị quét (giá
  gốc/giảm/giá sau, ghi chú trần pháp lý 50%/tập trung).
- Commit 4 (commit này) — kiểm chứng Mục 7 + tài liệu + UAT, không
  tính năng mới, không sửa defect (static gate không phát hiện lỗi
  rõ ràng trong phạm vi Đợt 5).

## Ma trận kiểm chứng Mục 7 — đã phủ ở đâu, Commit 4 bổ sung gì

Có sẵn từ Commit 1–3 (tests NOT_RUN phía Muse):

- Commit 1: `PromotionDot5Commit1MigrationPgTest` (cột/UNIQUE/CHECK
  tập trung/claim-release unique/audit trigger/snapshot OrderItem,
  seed PROMOTION_MANAGE + grant ACTIVE), `PromotionDot5Commit1EntityTest`
  (giờ tường Asia/Ho_Chi_Minh không lệch 7 tiếng, mặc định không tập
  trung, item mang unitCode), EffectivePermissions PROMOTION_MANAGE.
- Commit 2a: `PromotionDot5Commit2aEngineTest` (tie-break BEST_PRICE
  đủ 5 tầng, PRIORITY 3 tầng đầu, comparator bắc cầu mọi bộ ba +
  TimSort, Lon không áp Thùng, STACKING/BUY_X_GET_Y dữ liệu cũ không
  áp, FIXED_PRICE >= giá hiệu lực bỏ qua, minQuantity, biên nửa mở
  `[startsAt, endsAt)`, PRICE_NOT_CONFIGURED không giảm, giá 0 không
  âm, trần 50% clamp DOWN + capped + tập trung vượt trần, cạn ngân
  sách rớt hạng + quantity nhân ước tính, empty guard, batch 50 dòng
  đúng 3 query); `PromotionClaimApiTest` (claim idempotent, hết ngân
  sách/cross-tenant, trả hàng không hoàn suất, releaseRef một lần,
  race logic suất cuối một thắng); `PricingPromotionRegressionTest`
  (BigDecimal không âm, minQuantity, BEST_PRICE không cộng dồn,
  mixed policy comparator, phân trang/sort).
- Commit 2b: `PromotionDot5Commit2bApiTest` (GROUP/STORE ghi 403,
  GROUP list rỗng/anh em 404, STORE detail Điểm khác 404, Chuỗi anh
  em 404, STACKING/BUY_X_GET_Y/thiếu unit/PERCENT > 50 ghi 400 đúng
  mã, tạo DRAFT + audit + cờ DTO, sửa PUBLISHED 409, expectedVersion
  update 400/409, cancel thiếu reason 400 + audit, publish PERCENT
  > 50 / AMOUNT vượt trần / PRICE_NOT_CONFIGURED 400 đúng mã, tập
  trung + legalReference publish qua + audit, clone PUBLISHED →
  DRAFT claimed reset + audit, xóa PUBLISHED 409/xóa nháp + audit,
  list lọc literal `%_lon` trước phân trang + STORE visibility).
- Commit 3: `promotion-list.page.spec.ts` trong feature (contract
  API unitCode/expectedVersion, lỗi publish trần/giá tiếng Việt,
  chặn ends <= starts/thiếu unit/PERCENT > 50/legalReference/cancel
  reason ở form, POS snapshot đúng đơn vị Lon không áp Thùng, đơn cũ
  không snapshot không bịa giảm, NG0101 effect không lặp, onLazyLoad
  chống đúp, keepNotice, publish lỗi giữ modal + reason, PUBLISHED
  không đường sửa, GROUP chưa chọn/đã chọn Chuỗi con chỉ đọc, STORE
  chỉ đọc, đổi workspace đóng modal/hủy stale/không kẹt saving).

Commit 4 bổ sung (chỉ tầng còn thiếu, không trùng lặp):

- `PromotionDot5Commit2aEngineTest`: tie-break PRIORITY tầng
  startsAt sớm → promotionId tăng; phạm vi Điểm khác không áp,
  DRAFT/CANCELLED không vào engine; checkout clamp AMOUNT_OFF và
  FIXED_PRICE dưới giá hiệu lực khi danh nghĩa vượt trần 50% +
  capped, FIXED_PRICE trong trần giảm đúng chênh lệch không capped.
- `PromotionDot5Commit2bApiTest`: tập trung thiếu legalReference ghi
  400 `PROMOTION_LEGAL_REFERENCE_REQUIRED`; sửa DRAFT thành công +
  audit UPDATE; publish FIXED_PRICE vượt trần 400
  `PROMOTION_EXCEEDS_LEGAL_CAP`; expectedVersion thiếu ở
  publish/clone 400, cancel lệch version 409; clone CANCELLED →
  DRAFT claimed reset; GROUP xem chi tiết chưa chọn Chuỗi con 404
  `PROMOTION_MERCHANT_NOT_SELECTED`.
- `PromotionDot5Commit1MigrationPgTest`: 4 index V5_147 tồn tại, bất
  biến dữ liệu tập trung luôn kèm legalReference, khoảng tz hợp lệ,
  chương trình PUBLISHED không còn item thiếu unit_code (đọc NOTICE
  dirty-data trước khi kết luận).
- `promotion-list.page.spec.ts`: clone PUBLISHED qua modal gửi
  expectedVersion + name, notice nhân bản sống qua reload
  (keepNotice).

Chưa xác nhận được phía Muse (NOT_RUN): race đồng thời thật hai
request claim suất cuối/publish-cancel cùng phạm vi trên PostgreSQL,
deadlock thứ tự khóa, EXPLAIN index trên dữ liệu đủ lớn, backfill/
NOTICE V5_147 trên dữ liệu QA thật, frozen cart/Order snapshot
end-to-end qua POS thật. Chỉ kết luận sau Owner chạy lệnh dưới + UAT.

## Static quality gate Commit 4 (rà tại HEAD Commit 3 `75a6b69`)

- Đường ghi STACKING/BUY_X_GET_Y: chỉ còn nhánh chặn 400
  (`PROMOTION_STACKING_NOT_ALLOWED` ở create/update, publish, clone;
  `PROMOTION_METHOD_NOT_ALLOWED` ở validate item + publish) và engine
  bỏ qua dữ liệu cũ không áp. Không đường ghi nào tạo được hai loại
  này.
- JOIN Pricing ↔ Promotion: không có JOIN SQL trong
  PromotionService/PromotionSelection/PromotionEvaluationService/
  PromotionController/PromotionRepository; giá hiệu lực đi qua
  PricingQueryApi (Java API), engine nhận snapshot giá.
- Keyword tìm kiếm: `locate(lower(:keyword), lower(p.name)) > 0` ở
  PromotionRepository, không `LIKE` (ký tự `%/_` không thành
  wildcard).
- Permission catalogue BE/FE: `permission-catalogue.json` hai phía
  byte-identical, có PROMOTION_MANAGE; guard menu FE
  PROMOTION_MANAGE/READ/CATALOG khớp mã đọc Backend, controller
  RequirePermission gồm MANAGE/READ/CATALOG + legacy
  CREATE/UPDATE/DELETE/MANAGEMENT song song.
- Spec FE đúng vị trí trong feature promotion-list; không dòng TS
  bắt đầu bằng `as`/`satisfies` trong promotion-list page/api/spec
  và order-create.page.ts.
- Tiền: BigDecimal, không `double/float` trong
  PromotionSelection/PromotionMath/PromotionEvaluationService.
- Cân bằng ngoặc file test/spec bổ sung: delta cân bằng; lệch tuyệt
  đối `{}`/`()`/`[]` là chuỗi literal có sẵn từ trước (vd
  `[startsAt, endsAt)` trong comment/test), không phải lỗi cú pháp
  mới.
- Defect fixable trong phạm vi Đợt 5: không phát hiện ở static gate,
  nên Commit 4 không sửa code sản phẩm.

## Checklist UAT Owner (tuần tự, RAM thấp)

Chạy tuần tự từng bước, không build/test song song. Ghi lại NOTICE/
log và kết quả từng bước; bước nào đỏ thì dừng, báo SHA + log +
URL/status, không tự sửa dữ liệu thật.

1. **Sao lưu DB QA** trước khi pull/restart (bản sao khôi phục được),
   ghi thời điểm sao lưu.
2. Pull đúng HEAD Commit 4 được báo cáo trên nhánh
   `muse/promotion-dot5-multi-uom`, xác nhận HEAD khớp SHA báo cáo
   và chuỗi `df94056 → 4a3e5a2 → 0cc3afd → a327be6 → 75a6b69 →
   Commit 4`.
3. Restart Core để Flyway áp **V5_147**; đọc toàn bộ NOTICE:
   `unit_code` chưa ánh xạ được đơn vị cơ sở, khoảng
   `ends_at <= starts_at`/lệch tz, STACKING/BUY_X_GET_Y đang
   PUBLISHED, NOT NULL/CHECK bị bỏ qua vì dữ liệu bẩn. NOTICE > 0 ở
   nhóm bẩn: dừng UAT phần liên quan, báo số lượng, chờ xử lý dữ
   liệu — không auto-repair, không gán đơn vị phụ thành đơn vị cơ sở.
4. Test chọn lọc Backend (tuần tự):

   ```bash
   mvn -Dtest=PromotionDot5Commit2aEngineTest,PromotionDot5Commit2bApiTest,PromotionDot5Commit1EntityTest,PromotionClaimApiTest,PricingPromotionRegressionTest,EffectivePermissionsTest test
   ```

5. PgTest migration (đặt env QA local, không mở cổng DB ra ngoài;
   thiếu env thì test tự skip và skip không phải PASS):

   ```bash
   QA_CORE_DB_USER=<user-qa> QA_CORE_DB_PASSWORD=<mat-khau-qa> mvn -Dtest=PromotionDot5Commit1MigrationPgTest test
   ```

6. Full Backend test:

   ```bash
   mvn clean test
   ```

7. FE Merchant Portal (catalogue quyền FE đã đụng ở Commit 1 nên
   chạy thêm System Portal):

   ```bash
   npm run test:merchant
   npm run build:merchant
   npm run test:system
   npm run build:system
   ```

8. **UAT nghiệp vụ** trên UI + POS (Chuỗi Kinh Doanh quản trị):
   - Tạo DRAFT giảm cho **Lon**, publish; POS bán Lon thấy giảm đúng
     trên đơn đã chốt (giá gốc/giảm/giá sau + tên chương trình),
     **Thùng không giảm** theo chương trình Lon.
   - Thử PERCENT_OFF > 50 không tập trung: form chặn, ép qua API
     cũng 400; AMOUNT_OFF/FIXED_PRICE vượt trần theo giá hiệu lực
     publish bị chặn đúng mã; cặp product/unit chưa cấu hình giá
     publish báo `PROMOTION_EFFECTIVE_PRICE_REQUIRED`.
   - Chương trình tập trung vượt 50%: thiếu legalReference bị chặn,
     khai căn cứ pháp lý thì publish được và POS/đơn ghi nhận tập
     trung, không gắn cờ capped.
   - Hai chương trình chồng nhau cùng Lon: BEST_PRICE chọn giảm lớn
     nhất, PRIORITY thắng BEST_PRICE khi khác policy, hòa thì Điểm
     thắng Chuỗi/priority/startsAt/id theo Mục 10.1; không cộng dồn.
   - Sửa chương trình PUBLISHED bị chặn (không nút sửa, API 409);
     cancel bắt buộc reason 1..500; clone tạo DRAFT mới claimed
     reset, sửa rồi publish lại được; xóa nháp được, xóa
     PUBLISHED/CANCELLED bị chặn.
   - Hệ Thống (chưa chọn và đã chọn Chuỗi con) và Điểm chỉ đọc,
     không nút ghi; Chuỗi anh em không thấy chương trình của nhau.
   - Ngân sách cạn: chương trình mạnh hết ngân sách thì đơn mới rớt
     xuống chương trình hợp lệ kế tiếp, không lỗi; race suất cuối
     chỉ một đơn thắng, đơn còn lại 409 `PROMOTION_QUOTA_EXCEEDED`.
   - Hủy đơn trước hoàn tất: claim được release, ngân sách hoàn lại
     đúng một lần kể cả hủy lặp; **trả hàng sau hoàn tất không hoàn
     suất/ngân sách** — Owner xác nhận supersede DEC-08 tại bước này.
   - Đơn cũ trước Đợt 5 giữ nguyên snapshot giá/giảm; giỏ frozen
     không đổi giảm khi chương trình thay đổi sau freeze; giá 0 hàng
     tặng không bị giảm âm; sản phẩm chưa cấu hình giá không ăn
     khuyến mãi.
9. **UAT chuỗi liên đợt** Category → Media → UOM/VAT → Product →
   Pricing → Promotion → Order: danh mục → ảnh → đơn vị/VAT → sản
   phẩm đa đơn vị Lon/Thùng → giá từng đơn vị → chương trình giảm
   Lon → POS quét barcode Lon/Thùng → bán thử → hóa đơn snapshot
   giá/đơn vị/VAT/giảm. Đứt ở khâu nào ghi rõ khâu đó.
10. Đối soát sau UAT: mẫu chương trình cũ đúng giờ Asia/Ho_Chi_Minh
    (không lệch 7 tiếng), item cũ mang đơn vị cơ sở, audit
    `promotion_change_audit` đủ CREATE/UPDATE/PUBLISH/CANCEL/CLONE/
    DELETE_DRAFT, ngân sách claimed khớp tổng giảm đã chốt trên đơn.

## Giới hạn đã biết và rủi ro

- **Giỏ POS chưa preview giảm trước checkout:** POS chỉ hiển thị
  snapshot khuyến mãi Backend đã chốt trên đơn; giỏ chưa tạo đơn
  không hiện số giảm dự kiến vì chưa có contract preview theo đơn vị
  + quyền POS tương ứng. Cần quyết định/contract riêng, không bịa số
  giảm phía FE.
- **Chọn Điểm trong modal** lấy từ `storeContext` hiện hữu; Chuỗi
  nhiều Điểm cần kiểm tra đủ danh sách Điểm chọn được ở UAT runtime.
- **Ánh xạ hạn mức:** kế hoạch Mục 10.2 nói `max_claims/claimed_count`
  nhưng schema thật là ngân sách tiền `budget_amount/
  budget_claimed_amount`; rớt hạng/claim/release đều theo ngân sách
  tiền. Nếu Owner muốn hạn mức theo số lượt thì là quyết định riêng.
- **Supersede DEC-08:** trả hàng sau hoàn tất không hoàn suất theo
  quyết định Đợt 5 Mục 2.7, ngược cơ chế hoàn ngân sách cũ; chờ Owner
  xác nhận ở UAT bước 8.
- **Dữ liệu bẩn:** item không ánh xạ đơn vị cơ sở, khoảng thời gian
  sai, STACKING/BUY_X_GET_Y đang PUBLISHED: migration NOTICE + dừng
  ràng buộc liên quan, Owner xử lý dữ liệu rồi mới kết luận; chương
  trình STACKING/BUY_X_GET_Y cũ đọc được nhưng engine không áp,
  publish/clone bị chặn cho tới khi tạo lại BEST_PRICE/PRIORITY.
- **Đợt 4/3B chưa UAT sạch:** giá hiệu lực, sản phẩm đa đơn vị và
  NG0101 đồng bộ `a327be6` đều IMPLEMENTED_UNVERIFIED; lỗi ở các
  tầng đó có thể lộ qua UAT Promotion.
- **Gateway/WorkingContext:** route/CSRF/header cho
  `/api/v1/catalog/prices/promotions` nằm ngoài repo; 403 bất thường
  kiểm tra header ngữ cảnh `X-Context-Type/Id` trước khi kết luận
  Backend sai. Hệ Thống ghi được chương trình Chuỗi con là lỗi phân
  quyền, dừng UAT và báo.
- Nhánh chưa merge/deploy; không DROP cột thời gian cũ, legacy
  `PROMOTION_*` hay contract cũ trong đợt này.
