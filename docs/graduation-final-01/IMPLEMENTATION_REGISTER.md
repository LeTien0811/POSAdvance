# POS ADVANCE — Implementation Register (GRADUATION-FINAL-01)

HEAD bàn giao: **`0aa8d20`** · Branch `muse/graduation-release-candidate` · PR #3 draft
(chưa merge/rebase/deploy). Migration mới nhất **V5_110**; `V5_74` reserved.
Checklist chạy trên máy Owner: `LOCAL_BUILD_UAT.md` + `preflight.sql` cùng thư mục
(không phụ thuộc workspace nội bộ).

## DEC-QUALITY-01 Revision 3 — Quality-First (áp dụng từ 17/12/2026)

Thứ tự ưu tiên: (1) chính xác nghiệp vụ, (2) toàn vẹn/an toàn dữ liệu,
(3) kiến trúc + Domain Ownership, (4) bảo toàn chức năng hiện hữu,
(5) khả năng kiểm chứng, (6) mức độ hoàn thành phạm vi, (7) tốc độ.
Không đánh đổi năm tiêu chí đầu để tăng số lượng công việc/commit/file.

**Quality Gate bắt buộc trước khi đánh dấu một cụm hoàn thành:** đúng yêu cầu
Owner đã duyệt; không vi phạm Module Boundary; không mất method/validation/
permission/business rule hiện hữu; interface–implementation–caller tương
thích; tenant scope + authorization đã kiểm tra; transaction/rollback/
concurrency/idempotency nhất quán; không migration lỗi hay thay đổi dữ liệu
trái phép; Backend–Frontend đồng bộ contract; regression test phù hợp đã bổ
sung; build/test thực thi nếu môi trường cho phép. Runtime bị chặn thì vẫn
hoàn thành static verification và ghi **IMPLEMENTED_UNVERIFIED**, không ghi
VERIFIED. Phát hiện regression thì sửa regression trước khi mở rộng chức
năng phụ thuộc. Patch tích hợp trên candidate mới nhất, không stale-base
overwrite; không nhiều agent sửa cùng file/shared contract thiếu coordination.

**Stabilization Phase:** ưu tiên ổn định candidate hơn mở rộng chức năng mới —
rà soát method bị xóa còn caller, validation/business rule bị mất, stale-base
overwrite, API/DTO lệch, SQL migration/trigger không hợp lệ, vi phạm Modular
Architecture, authorization/tenant scope suy yếu. Không audit lại toàn bộ dự
án, không rewrite kiến trúc ngoài phạm vi. Một yêu cầu không hoàn thành chỉ
vì đã có source/commit; không bàn giao Local UAT khi còn lỗi implementation
đã xác định và xử lý được.

## Phân loại trạng thái

| Trạng thái | Ý nghĩa |
|---|---|
| IMPLEMENTED_UNVERIFIED | Đã có trong source candidate, chưa có bằng chứng build/test/runtime |
| VERIFIED | Chỉ khi có bằng chứng thực thi (hiện chưa mục core nào đạt) |
| BLOCKED_BY_ENVIRONMENT | Maven/Java download bị chặn (`other_tcp` Deny) → compile/test/migration NOT_RUN |
| AWAITING_OWNER_DECISION | Quyết định nghiệp vụ/pháp lý chưa duyệt, không tự suy diễn |
| IMPLEMENTATION_PENDING | Đã duyệt nhưng chưa triển khai (nêu rõ bên dưới) |

## Đã triển khai (IMPLEMENTED_UNVERIFIED, tests NOT_RUN trừ ghi chú)

- **IAM/Authorization/tenant:** canonical permission catalog từ consumer (seed chỉ
  khi có endpoint proof, còn lại PLANNED/UNRESOLVED fail-closed), grant
  classification REDELEGABLE/PROTECTED/SERVICE_ONLY/SYSTEM_ONLY/NULL, capability
  Selected/Enabled/Readiness/Effective tách biệt, WorkingContext + tenant scope
  backend, switch WorkingContext chỉ tới Store trong visible stores, session
  `storeId` null trả JSON null.
- **Catalog/Product/Inventory:** ProductTemplate canonical + adopt chống trùng,
  Product Type cố định, Business Activity, category replacement có khóa +
  status wiring FE (đổi trạng thái/code/activityCode lưu thật, lỗi 409 hiện
  hướng dẫn), SERVICE không theo dõi tồn ở mọi đường tạo/copy, Store Selling
  Policy qua Merchant module API (không SQL xuyên schema), lot priority thủ công.
  Regression đã khôi phục tại HEAD này: `lockActiveCategory()` (khóa
  `FOR UPDATE` rồi kiểm tra ACTIVE + thuộc Merchant, SYSTEM initial được phép,
  Merchant khác 404) khớp interface/caller gán sản phẩm;
  `getReplacementPreview()` phía Angular khớp caller + endpoint backend;
  validation ProductKind/Business Capability/canonical UoM ở điểm tạo nguyên
  tử (capability chưa cấu hình fail-closed 409, MIXED thiếu kind bị chặn, kind
  ngoài capability bị chặn, unit ngoài danh mục SYSTEM/inactive bị chặn và
  lưu mã chuẩn hoá) — bảo toàn guard SERVICE + copy giữ kind;
  `expectedVersion` category update end-to-end (FE payload → DTO → kiểm tra
  version, lệch → 409 `CATEGORY_VERSION_CONFLICT`, không ghi đè).
- **Module boundary:** StoreSelling qua `MerchantStoreAssignmentApi`,
  ProductManagement qua Category query APIs (batch, không N+1); Accounting/
  Finance/Tax chạm schema của mình, cross-module qua `.api`.
- **Order/POS/Finance:** giá không fallback 0, snapshot giá/VAT/COGS bất biến,
  POS cash confirm vào MoneyAccount idempotent fail-closed, cashbook/transfer
  idempotency + BCR-01 outcome reconciliation (không manual discard).
- **Debt BCR-02 + legacy:** phân bổ thủ công (không FIFO), legacy repayment
  chưa/phân bổ một phần chặn thu/điều chỉnh mới tới khi đối soát thủ công đúng
  tổng từng entry (Web UI + Mobile cảnh báo), trigger V5_109 tổng credit ≤
  tổng CHARGE, V5_110 DELETE sổ nợ bất biến + scope cũ khi chuyển CHARGE.
- **Returns BCR-03:** recognition/settlement tách, VAT từ snapshot lũy kế có
  trần, COGS chỉ RESTOCK khi nhận hàng thật, giảm nợ đúng CHARGE gốc, refund
  phần còn lại, manual bank refund có bằng chứng (không giả lập provider).
- **Accounting/Tax:** mapping versioned DRAFT→APPROVED→RETIRED, validate COA
  active/postable + bản chất category/nature theo vai trò + không trùng mã hai
  vai trò + chống APPROVED chồng lấn (service lock và trigger V5_110), posting
  obligation bền vững + retry/recovery, COGS từ snapshot (null = thiếu bằng
  chứng, không phải 0), tax aggregation DRAFT + returns netting + completeness
  DEBT AWAITING_PAYMENT/thiếu bằng chứng VAT hiển thị trên UI, đối soát VAT
  toàn kỳ. Không tự động nộp tờ khai.
- **Gateway:** CSRF matcher đúng contract Spring Security
  `ServerWebExchangeMatcher` (`Mono<MatchResult>` match/notMatch; chỉ miễn
  `POST /api/v1/auth/mobile/exchange` + safe methods, mutation khác vẫn cần
  token) — bản lambda `Mono<Boolean>` trước đây không compile.
- **Mobile (workstream độc lập):** system-browser auth + PKCE S256 thật
  (verifier một lần, code tiêu huỷ khi sai verifier), SESSION cookie qua
  resolver bean, CSRF bootstrap, logout clear cookie/context, AppShell wiring
  typed DTO, response lệch contract báo lỗi thay vì rỗng/0, stale-context guard.
  `PostingObligation` đọc đúng contract Backend `ObligationSummary`
  (`sourceType`/`eventKey`/`totalAmount`/`retryCount`; `totalAmount` lệch
  contract báo lỗi thay vì ẩn số tiền, thiếu `id`/`status` bị reject).
  Flutter từng analyze sạch + 19/19 test trên bản local trước các batch gần
  nhất — cần chạy lại tại HEAD này.
- **Migration integrity:** V5_75–V5_110 additive (ngoại lệ V5_85 predicate đã
  được Owner duyệt sửa), preflight read-only chạy được khi thiếu bảng
  allocation/entry, kiểm tra allocation scope/loại/tổng, legacy một phần, tổng
  công nợ lịch sử, mapping chồng lấn, delegable lệch classification, V5_85
  checksum reconciliation. V5_110 đã sửa `SELECT DISTINCT … ORDER BY` (DISTINCT
  vào subquery, ORDER BY ngoài — bản cũ bị Postgres reject runtime) và lock
  ordering trigger: mapping overlap khóa cả scope OLD+NEW theo thứ tự cố định,
  allocation trigger lấy cùng advisory lock Merchant+khách như service trước
  khi khóa entry row (chống deadlock với repay/return adjustment).

## Chưa hoàn thành / chờ quyết định

- **BLOCKED_BY_ENVIRONMENT:** compile/test/build/migration runtime toàn bộ
  backend + Angular; gateway route precedence, SESSION cookie đọc lại, XSRF
  sau exchange, DTO mobile đối chiếu backend thật — cần Local Build/UAT.
- **AWAITING_OWNER_DECISION:** tax point/kỳ pháp lý chính thức; catalog
  PLANNED codes chưa consumer (seed = fake readiness, không seed); session
  revocation/toàn thiết bị contract; dashboard aggregate/catalog mobile
  contract bổ sung; V5_85 repair nếu DB đã áp 5.85 với checksum cũ.
- **IMPLEMENTATION_PENDING (đã biết, không che giấu — phân biệt với
  BLOCKED_BY_ENVIRONMENT ở trên):** provider refund tự động bank/PayOS (hiện
  manual có bằng chứng theo duyệt), category filter nạp danh sách productId
  (cân nhắc projection phân trang nếu chậm ở UAT). `expectedVersion` category
  đã wiring end-to-end, không còn thuộc mục này. Lỗi implementation đã xác
  định và xử lý được không chuyển thành trách nhiệm Local UAT của Owner.

## Điều kiện bàn giao

Không tuyên bố VERIFIED/PRODUCTION_READY khi chưa có bằng chứng thực thi.
Owner chạy `LOCAL_BUILD_UAT.md` tại HEAD thực tế, gửi lại biên bản mục 6;
lỗi build/UAT quay lại vòng sửa–kiểm tra regression, không merge trước UAT.
