# POS ADVANCE — Local Build / UAT thống nhất (GRADUATION-FINAL-01)

Branch `muse/graduation-release-candidate`, PR #3 draft, HEAD bàn giao **`0aa8d20`** (ghi HEAD thực tế nếu khác khi chạy); migration kỳ vọng mới nhất **V5_110**, `V5_74` reserved (không lấp, Flyway out-of-order). Trạng thái phía triển khai: IMPLEMENTED_UNVERIFIED theo **DEC-QUALITY-01 Revision 3 Quality-First** (Quality Gate: bảo toàn method/validation/permission hiện hữu, interface–implementation–caller tương thích, tenant/authorization, transaction/concurrency/idempotency, migration hợp lệ, Backend–Frontend đồng bộ contract, regression test; runtime bị chặn vẫn static verification, không ghi VERIFIED); backend/Angular compile-test-migration **NOT_RUN** (BLOCKED_BY_ENVIRONMENT, phân biệt với IMPLEMENTATION_PENDING trong register), Flutter local từng đạt analyze sạch + 19/19 unit/widget (trước các batch mobile gần nhất, cần chạy lại). Không merge/rebase/deploy, không tự `flyway repair`/reset/sửa dữ liệu. Register trạng thái: `IMPLEMENTATION_REGISTER.md` cùng thư mục.

## 0. Preflight (bắt buộc, read-only)
```bash
git fetch && git rev-parse --short HEAD
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f docs/graduation-final-01/preflight.sql
```
- [ ] Backup DB; chạy cả DB fresh và DB upgrade.
- [ ] Mục 1–3,6 preflight phải 0 dòng; mục 4 liệt kê repayment/return-adjustment lịch sử chưa allocation hoặc phân bổ một phần (đối soát nghiệp vụ, không FIFO tự động), mục 7 tổng công nợ lịch sử theo khách (credit vượt CHARGE / balance âm phải 0 dòng), mục 5 liệt kê constraint NOT VALID kỳ vọng trước V5_107. Preflight chạy được cả khi DB chưa có bảng allocation/entry (mục thiếu bảng báo NOTICE và bỏ qua, không lỗi).
- [ ] Nếu DB đã có `5.85 success=true` (mục 6) mà checksum khác file hiện tại: **dừng**, báo Owner quyết repair riêng; DB mới/chưa qua V5_85 chạy bình thường.

## 1. Build tuần tự (RAM thấp)
- [ ] Gateway `mvn test` (CSRF matcher đúng contract `ServerWebExchangeMatcher`/`MatchResult`: chỉ miễn `POST /api/v1/auth/mobile/exchange` + safe methods; start POST, exchange trailing-slash, DELETE session thiếu token → 403, GET bình thường).
- [ ] Platform `mvn -DskipTests package`; Angular `npm ci` + build merchant/system; Flutter `flutter analyze` + `flutter test`.
- [ ] Ghi lỗi đầu tiên nguyên văn; không sửa vòng để qua build.

## 2. Hành trình core
- [ ] Đăng ký/đăng nhập/onboarding Group→Merchant→Store, capability Selected≠Effective, role/preset capability-aware, actor thiếu quyền 403 không đá login, cross-tenant 403/404 không lộ dữ liệu.
- [ ] Category/Product: template theo Business Activity, Product Type cố định, adopt không trùng, category replacement (modal hiện đúng `affectedProductCount` từ replacement-preview, lỗi preview không chặn xác nhận); gán sản phẩm vào danh mục ACTIVE như cũ, danh mục INACTIVE/của Merchant khác bị chặn (`lockActiveCategory`), tắt/thay thế danh mục đồng thời với gán sản phẩm phải chờ nhau; sửa danh mục chỉ đổi ACTIVE→INACTIVE (không sản phẩm) lưu thật sau reload, danh mục có sản phẩm hiện hướng dẫn thay thế thay vì mã lỗi thô, sửa `code`/`activityCode` lưu được; mở sửa danh mục 2 phiên, phiên 1 lưu trước, phiên 2 lưu → thông báo conflict yêu cầu tải lại (`expectedVersion`, không ghi đè), sửa một phiên bình thường vẫn lưu; tạo SERVICE kèm `trackInventory=true` → 400 `SERVICE_INVENTORY_TRACKING_NOT_ALLOWED`, copy-on-customize SERVICE giữ kind + không theo dõi tồn; Merchant chưa cấu hình Business Activity tạo sản phẩm → 409 fail-closed, MIXED không khai kind → 400, kind ngoài capability → 400, `unitCode` lạ/inactive → bị chặn không tạo Product, unit thường hoá lưu mã chuẩn; Store Selling tắt bán chặn checkout, `storeId` Merchant khác → 404 (Store phải có MerchantStoreAssignment ACTIVE).
- [ ] Inventory/POS: giá không fallback 0, lot priority thủ công trước FEFO, quỹ tiền mặt đúng Store/cấp Merchant, confirm vào MoneyAccount idempotent, DEBT bắt buộc khách.
- [ ] Debt BCR-02: phân bổ thủ công đúng tổng/remaining/khách, không FIFO; trả đủ khoản chọn mới đóng đúng đơn; legacy repayment chưa allocation/phân bổ một phần bị chặn thu/điều chỉnh mới (`LEGACY_DEBT_REPAYMENT_UNALLOCATED...`) cho tới khi đối soát thủ công đúng tổng từng entry, không thu vượt nợ thực tế (V5_109 trigger tổng credit ≤ tổng CHARGE).
- [ ] Finance BCR-01: cashbook/transfer ambiguous đối soát bằng idempotency key, không manual discard.
- [ ] Accounting: mapping DRAFT→APPROVED validate COA active/postable/overlap/capability + bản chất category/nature theo vai trò (doanh thu/VAT/COGS/tiền/phải thu/tồn/returns/clearing) và một mã không gánh hai vai trò, retire giữ lịch sử; posting sale/COGS/receivable/repayment/returns từ snapshot, obligation retry đúng policy; duyệt mapping song song chồng lấn một 409.
- [ ] Returns BCR-03: recognition/settlement tách, VAT snapshot lũy kế không vượt gốc, COGS chỉ inspect RESTOCK, DEBT giảm đúng CHARGE gốc, remaining refund chi đúng phần còn, manual bank refund bắt buộc quỹ BANK/E_WALLET + mã giao dịch, replay không chi trùng.
- [ ] Tax: aggregation theo kỳ, returns netting theo `approved_at`, CSV `RETURN_NETTING`, VAT đơn DEBT AWAITING_PAYMENT hiện completeness/warning (số đơn + VAT, số case trả hàng thiếu bằng chứng VAT) và reconcile không matched oan; không tự suy diễn tax point.

## 3. Mobile (workstream độc lập)
- [ ] System-browser start→Keycloak→callback đúng scheme/state→exchange một lần kèm PKCE verifier (thiếu/sai verifier → 401, code bị tiêu huỷ không dùng lại)→`/me` 200; sai state/code dùng lại/hết hạn reject; kiểm SESSION cookie encoding qua resolver bean, route precedence, XSRF cookie sau exchange, mutation đầu tiên có `X-XSRF-TOKEN`.
- [ ] `allowedFeatureIds` kebab; `customer-debt` chỉ khi `PAYMENT_DIRECTORY`, `work-queue` chỉ khi `ACCOUNTING_RECONCILIATION`; switch WorkingContext tới Store ngoài visible stores → 403, đổi chồng nhau không hiện tenant cũ/stale response; logout xong `/me` 401 và clear SESSION/XSRF/context.
- [ ] Response không hợp lệ không hiển thị rỗng/0 giả; khách có legacy debt chưa phân bổ hiện cảnh báo `legacyUnallocatedAmount` trên Mobile + Web, không hiện như nợ thường; danh sách posting obligation hiện đúng `sourceType`/`eventKey`/`totalAmount`/`retryCount` từ Backend, `totalAmount` lệch contract báo lỗi thay vì ẩn số tiền.

## 4. Database integrity
- [ ] Flyway fresh + upgrade tới V5_110; VALIDATE fail thì ghi constraint + dữ liệu vi phạm, không tự sửa.
- [ ] Allocation sai scope/loại/vượt tổng bị reject; entry đã phân bổ không sửa merchant/customer/type/amount; ghi credit trực tiếp vượt tổng CHARGE của khách bị V5_109 reject; DELETE entry/allocation sổ nợ bị V5_110 reject, chuyển CHARGE sang khách khác để lại credit vượt ở scope cũ bị reject; hai mapping APPROVED chồng hiệu lực bị V5_110 reject kể cả duyệt/ghi song song hoán đổi scope (một qua, một `POSTING_MAPPING_APPROVED_OVERLAP`); allocation trực tiếp song song với repay cùng khách không deadlock; Flyway fresh/upgrade tới V5_110 không lỗi `SELECT DISTINCT … ORDER BY`; delegable lệch grant_classification bị CHECK V5_110 reject (preflight mục 8–9 phải 0). Nếu DB nào đã áp V5_110 bản trước sửa: checksum lệch — dừng, đối soát read-only, không repair/reset.

## 5. Tồn đọng đã biết (không phải lỗi UAT)
Provider refund tự động bank/PayOS (hiện manual có bằng chứng), catalog PLANNED chưa consumer, thu hồi phiên mọi thiết bị.

## 6. Biên bản gửi lại
HEAD, kết quả preflight, lệnh build, PASS/FAIL từng mục, log lỗi đầu tiên nguyên văn, `allowedFeatureIds` thực tế, XSRF cookie có/không.
