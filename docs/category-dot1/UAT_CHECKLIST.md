# Checklist UAT — Category đợt 1 (chuẩn hóa & tối ưu)

> Trạng thái: **IMPLEMENTED_UNVERIFIED** — 7/7 commit trên nhánh
> `muse/system-roles-catalogue`, tests phía Muse **NOT_RUN** (không
> chạy được Maven/PostgreSQL/Angular). Không ghi PASS/VERIFIED cho
> tới khi Owner chạy đủ lệnh dưới đây và UAT hai portal. Không
> merge/deploy trước Owner UAT (DEC-QUALITY-01 Rev 3).

## 1. Chuỗi commit

| # | Nội dung | SHA |
|---|---|---|
| 1/7 | owner_merchant_id, V5_137, seed quyền, audit table | `e37fcec` |
| 2/7 | Query/Dependency APIs canonical, FOR SHARE | `056a344` |
| 3/7 | Backend System Category CRUD/audit/expectedVersion | `dcfbad9` |
| 4/7 | Backend Customer WorkingContext, copy-customize | `2d8cf0b` |
| 5/7 | FE System Portal quản trị Category | `8340b2f` |
| 6/7 | FE Merchant Portal hai tab, copy-customize | `de3c835` |
| 7/7 | Kiểm chứng bổ sung + tài liệu này | commit chứa file này |

## 2. Lệnh build/test cho Owner (chạy tuần tự, RAM thấp)

```powershell
# 0) Lấy code, xác nhận HEAD là commit 7/7
git fetch origin
git checkout muse/system-roles-catalogue
git pull
git log -n 8 --oneline

# 1) Backend Core: test Category trước, rồi toàn bộ
cd PosAdvance\posadvance-platform
mvn -Dtest="Category*Test,SystemCategory*Test,CanonicalCatalogEndpointPermissionTest" test
mvn clean test

# 2) PgTest migration + concurrency (cần DB QA đã áp V5_137, xem mục 3;
#    thiếu env thì tự skip — skip không phải PASS)
$env:QA_CORE_DB_USER = "<user QA local>"
$env:QA_CORE_DB_PASSWORD = "<mật khẩu QA local>"
mvn -Dtest="CategoryOwnerMigrationPgTest,CategoryConcurrencyPgTest" test

# 3) Gateway
cd ..\GateWayFintech
mvn test

# 4) Frontend hai portal
cd ..\..\MerchantPosAdvanceUi
npm ci
npm run test:system
npm run build:system
npm run test:merchant
npm run build:merchant
```

Ghi lại: số test/fail/skip từng lệnh (PgTest phải **chạy thật**,
không skip, mới tính là bằng chứng migration/concurrency).

## 3. Restart Core (Flyway V5_137) + Gateway

1. Sao lưu DB QA trước khi restart lần đầu (V5_137 backfill
   `owner_merchant_id`, dọn dòng adopt cũ, thêm CHECK/partial
   unique/audit table/seed quyền; dữ liệu bẩn trùng mã hoặc
   ownership mơ hồ sẽ làm migration fail có thông điệp — dừng, báo
   lại số lượng, không tự sửa dữ liệu, không `flyway repair`).
2. Restart Core bằng cấu hình local hiện tại; kiểm tra log Flyway
   áp `V5_137` thành công, Core lên khỏe, không lỗi bean cycle.
3. Restart Gateway (route/CSRF/header WorkingContext theo BFF hiện
   trạng; lỗi CORS/CSRF xử lý ở BFF, không nới CORS ở Core).
4. Chạy lại PgTest mục 2 bước 2 sau restart.
5. Mở hai portal: System Portal (cổng 4201 khi `npm run
   serve:system`), Merchant Portal (cổng 4200 khi `npm run
   serve:merchant`); đăng nhập bằng tài khoản QA tương ứng.

## 4. UAT System Portal

- [ ] Menu Danh mục hệ thống chỉ hiện khi có `SYSTEM_CATEGORY_READ`
      hoặc `SYSTEM_CATEGORY_MANAGE` (song song legacy
      `SYSTEM_CATEGORY_MANAGEMENT`); tài khoản chỉ READ không thấy
      nút ghi; không quyền bị guard chặn.
- [ ] Danh sách chỉ Category SYSTEM (ACTIVE + INACTIVE), p-table
      lazy phân trang server, tìm kiếm literal (ký tự `%`/`_` không
      thành wildcard), lọc trạng thái, đổi lọc không kẹt trang cũ.
- [ ] Tạo mới: mã thiếu `SYS_` bị chặn; mã `SYS_` trùng (khác hoa/
      thường) báo 409 dễ hiểu, không lộ Merchant nào; tạo thành
      công hiện ngay sau reload, banner thành công giữ nguyên.
- [ ] Sửa: mã bất biến; hai tab cùng sửa một Category, tab lưu sau
      nhận 409 lệch phiên bản (expectedVersion), không ghi đè.
- [ ] Ngưng/kích hoạt: reason bắt buộc 1..500 sau trim, có bộ đếm;
      Category còn Product ACTIVE/Template PUBLISHED bị chặn 409
      kèm số tổng hợp (activeProductCount/publishedTemplateCount),
      không lộ tên Merchant/sản phẩm, modal + reason giữ nguyên.
- [ ] Không xem/sửa được Category riêng của Merchant từ System
      Portal (404 như không tồn tại).
- [ ] Actor Customer gọi đường System bị chặn; System thiếu quyền
      bị chặn.

## 5. UAT Merchant Portal

Chuẩn bị: Group có ít nhất 2 Merchant con; mỗi Merchant có Category
riêng + Product ACTIVE và INACTIVE gắn Category; một Store thuộc
Merchant 1.

- [ ] MERCHANT: hai tab Danh mục của doanh nghiệp / Danh mục hệ
      thống; tab doanh nghiệp thấy SYSTEM ACTIVE + riêng của mình
      (ACTIVE + INACTIVE), không thấy Category riêng của Merchant
      anh em; `productCount` chỉ đếm Product ACTIVE của đúng mình.
- [ ] MERCHANT tạo mới: mã `SYS_` bị chặn ở form và Backend (400);
      trùng mã trong cùng Merchant 409; Merchant khác dùng cùng mã
      vẫn tạo được.
- [ ] MERCHANT sửa/ngưng/kích hoạt Category riêng: expectedVersion
      lệch 409; reason tùy chọn, quá 500 bị chặn; không sửa/ngưng
      được Category SYSTEM (chỉ tùy chỉnh bản sao).
- [ ] Phương án C: từ Category SYSTEM ACTIVE mở Tùy chỉnh bản sao,
      mã mới không `SYS_`, chọn một phần sản phẩm chuyển (kể cả
      INACTIVE nếu chọn), `movedProductCount` đúng số duy nhất đã
      chọn, bản gốc bất biến, sản phẩm không chọn vẫn ở gốc; không
      chọn sản phẩm nào vẫn tạo được bản sao; nạp sản phẩm lỗi thì
      nút Lưu khóa kèm thử lại.
- [ ] Ngưng & thay thế: preview tách active/inactive/total; còn
      Product (kể cả chỉ INACTIVE) thì bắt chọn đích ACTIVE; đích
      là Category SYSTEM dùng trực tiếp không cần adopt, hoặc riêng
      của mình; sau thay thế cả Product INACTIVE đã chuyển, không
      còn sản phẩm nào trỏ Category đã ngưng; đích INACTIVE/của
      Merchant khác bị chặn.
- [ ] GROUP: chỉ đọc, banner hướng dẫn chuyển MERCHANT để ghi;
      chưa chọn Merchant con: tab hệ thống `productCount` hiện "—"
      kèm gợi ý, tab doanh nghiệp yêu cầu chọn con; chọn con nào
      thì `productCount` theo đúng Merchant đó; mọi nút ghi ẩn và
      gọi API ghi trực tiếp bị 403.
- [ ] STORE: chỉ đọc SYSTEM ACTIVE + riêng ACTIVE của Merchant chủ
      quản, không nút ghi, API ghi bị 403.
- [ ] Đổi WorkingContext/tab/lọc giữa chừng: modal đóng, dữ liệu
      context cũ không hiện lại, không kẹt trạng thái đang lưu;
      phân trang lazy không bắn đúp, trang hiện đúng.
- [ ] POS/tạo sản phẩm: chọn được Category SYSTEM ACTIVE và riêng
      ACTIVE của Merchant; Category INACTIVE/của Merchant khác
      không chọn được; tạo Product gắn Category SYSTEM đồng thời
      nhiều máy không bị xếp hàng chờ nhau.

## 6. Ma trận kiểm chứng mục 7 kế hoạch

| Nhóm | Đã có (test source) | Còn phải chứng minh khi chạy |
|---|---|---|
| N+1/empty IN | `CategoryDependencyCommit2aTest` guard rỗng; commit 7: 20 id summaries = 1 query, productCount 20 Category = 1 GROUP BY, blank/null không SQL | Số query thật trên DB (log Hibernate/JDBC) khi UAT danh sách 20 |
| Isolation | `CategoryScopeSecurityTest`, `CategorySummariesScopeTest`, `CategoryCustomerCommit4Test` (GROUP null count, GROUP/STORE 403, anti-enumeration), `SystemCategoryCommit3Test` (SYS_ 400, 409 tổng hợp) | UAT hai Merchant anh em + Group/Store mục 5 |
| Concurrency | Unit: annotation FOR SHARE/FOR UPDATE, replace khóa tăng dần trước Product (AB-BA), expectedVersion thiếu 400/lệch 409, trùng mã race map 409; PgTest commit 7: FOR SHARE song song, FOR UPDATE bị chặn, khóa tăng dần hai chiều, trùng mã 23505 | Chạy PgTest thật (không skip); race ngưng SYSTEM vs tạo Product gắn Category đó trên runtime |
| Phương án C | `CategoryCustomerCommit4Test` khử trùng/audit/SYS_/nguồn INACTIVE; commit 7: reassignSelected khử trùng+sắp xếp, lẫn tenant không UPDATE (rollback transaction caller) | UAT mục 5, gồm rollback khi lẫn productId Merchant khác qua API |
| Replacement | Preview tách active/inactive/total; commit 7: reassignAll không lọc status (ACTIVE+INACTIVE), update đúng Merchant | UAT mục 5 đích SYSTEM chưa adopt, đích INACTIVE/khác Merchant |
| Migration Commit 1 | `CategoryOwnerCommit1Test`, `CategoryOwnerMigrationPgTest` (cột/CHECK/unique/index/audit, adopt đã dọn, backfill đủ, grant ACTIVE SYSTEM_ADMIN/GROUP_OWNER/V2_MERCHANT_OWNER) | Restart Core áp V5_137 trên DB QA thật + PgTest chạy thật; onboarding Merchant độc lập mới nhận CATEGORY_READ/MANAGE |
| FE spec hai portal | System: quyền/menu/guard, reason giữ khi 409, keepNotice, lazy dedupe; Merchant: contract/context/expectedVersion, GROUP/STORE, tab guard, copy/replace keepNotice; commit 7 thêm: đổi workspace đóng modal/hủy request cũ, nạp sản phẩm copy lỗi khóa Lưu + thử lại | `npm run test:system`, `test:merchant`, build hai portal + UAT trình duyệt |

## 7. Dead code chưa xóa được bằng push-files

`push_files` của GitHub connector không hỗ trợ xóa file, nên commit
7/7 không xóa được các file sau (đã xác nhận không còn caller;
Owner xóa bằng git local rồi commit riêng, hoặc để đợt dọn sau):

- `MerchantPosAdvanceUi/src/app/features/dashboard/pages/products/components/category-adopt-modal/`
  (`.component.ts`, `.component.html`, `.component.spec.ts`) — FE
  không còn import; modal Tùy chỉnh bản sao đã thay thế ở commit 6.
- `PosAdvance/posadvance-platform/src/main/java/com/posadvance/platform/category/api/MerchantCategoryAssignmentWriteApi.java`
  và `.../internal/service/MerchantCategoryAssignmentWriteApiImpl.java`
  — endpoint `POST/PUT /merchant-assignments` và `/use-initial` đã
  gỡ ở commit 4; impl chỉ còn trả 410 `CATEGORY_ADOPTION_REMOVED`.
  Khi xóa hai file này phải sửa/xóa test
  `merchantAssignmentWriteIsGone` trong `CategoryOwnerCommit1Test`.
- Cột vật lý mirror `merchant_products.category_id` chưa DROP (logic
  đọc/ghi đã xóa ở commit 2; view catalog `SELECT *` và caller
  ngoài repo chưa chứng minh được) — cần quyết định/đợt riêng.

## 8. Báo cáo kết quả UAT

Gửi lại: HEAD đã chạy, kết quả từng lệnh mục 2 (test/fail/skip),
log Flyway V5_137, checklist mục 4-5 đạt/không đạt kèm ảnh chụp
lỗi, và mọi điểm dừng. Chỉ khi đủ bằng chứng mới chuyển trạng
thái khỏi IMPLEMENTED_UNVERIFIED.
