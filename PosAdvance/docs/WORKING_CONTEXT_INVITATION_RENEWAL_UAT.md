# Mời / Danh bạ kỳ / Gia hạn theo WorkingContext — Kiểm chứng batch 6 commit và checklist UAT

Ngày: 2026-12-19. Trạng thái: **IMPLEMENTED_UNVERIFIED — tests NOT_RUN phía
Muse, không PASS/VERIFIED**. Nhánh `muse/system-roles-catalogue`, không merge,
không deploy, không đụng System Catalogue.

## 1. Chuỗi commit

| # | SHA | Nội dung | Migration |
| --- | --- | --- | --- |
| nền | `104d7d2` | Customer Role: template copy + GROUP role audit | V5_134 |
| 1/6 | `c3c2e17` | Facade mời theo WorkingContext, Phương án A role, sửa Store invitation | **V5_135** `invitation_resend_cooldown_and_group_phone` |
| 2/6 | `d0d41bb` | Danh bạ kỳ theo context, sửa kỳ, đổi role | — |
| 3/6 | `f6c235b` | Gia hạn: duyệt trong nhánh, tự phục vụ member | **V5_136** `working_renewal_live_unique_excludes_applied` |
| 4/6 | `948fd1d` | FE form mời + danh bạ kỳ | — |
| 5/6 | `4ca65c1` | FE quản lý gia hạn + hộp thư ký của member | — |
| 6/6 | (commit này) | Kiểm chứng toàn diện, test bổ sung, sửa contract rõ ràng, tài liệu | — |

Thứ tự gia hạn giữ nguyên: Staff lập (DRAFT) → gửi member ký đúng revision
(PENDING_SIGNATURE) → member ký (PENDING_APPROVAL) → quản lý trong nhánh duyệt
(APPROVED) → scheduler áp dụng tạo kỳ mới riêng (APPLIED). Auto-approval lời
mời giữ nguyên khi người mời có quyền duyệt. Đích STORE đi Store native, đích
MERCHANT đi Staff invitation, đích GROUP đi Group invitation; không hồi sinh
DECLINED/REVOKED/EXPIRED, resend chỉ PENDING + cooldown 5 phút. Sửa kỳ trực
tiếp chỉ rút ngắn/timezone/PENDING kèm lý do; kéo dài/null chỉ qua gia hạn.
Gia hạn giữ nguyên role, đổi role là thao tác riêng trong danh bạ.

## 2. Rà soát tĩnh commit 6/6 và sửa đổi

Đã đối chiếu tại HEAD `4ca65c1`: signature/import BE, test stub, FE
import/route/template binding/API path+method, migration V5_135/V5_136,
permission thật đã seed, Gateway route/CSRF/header/PATCH, selector
`X-Merchant-Id` của facade, route mời cũ và staff-directory cũ.

Sửa trong commit 6/6:

1. **Gateway CORS thiếu `Idempotency-Key`** — facade mời FE gửi header này
   nhưng `SecurityConfig.corsConfigurationSource` chưa cho phép, preflight sẽ
   chặn tạo lời mời qua Gateway. Đã bổ sung; PATCH, `X-XSRF-TOKEN`,
   `X-Context-Type/Id`, `X-Merchant-Id` đã có sẵn. CSRF vẫn bắt buộc mọi
   mutation (kể cả PATCH sửa gia hạn), chỉ miễn POST mobile exchange và hai
   path nội bộ session. Có test Gateway khóa contract này.
2. **Hai trải nghiệm mời song song** — route cũ `/dashboard/staff/invitations`
   và mục menu "Lời mời nhân viên" còn tồn tại cạnh form mời + danh sách/
   gửi lại/thu hồi trong danh bạ kỳ. Đã thu hẹp: route cũ redirect về
   `directory`, bỏ mục menu cũ. Không xóa file `staff-invitations.page.*`
   (tránh xóa lớn trong đợt kiểm chứng; xóa hẳn là việc riêng sau UAT).
   Route accept `/staff-invitation/:id`, `/store-invitation/:id` không đổi.
   `staff-directory.page.*` cũ không có route/menu (đã thay bằng
   working-directory), giữ file, ghi nhận tại đây.
3. **Terminate chưa hủy đơn gia hạn sống** — kỳ bị chấm dứt chủ động vẫn còn
   đơn APPROVED chờ scheduler (apply bị chặn nhưng đơn treo). Terminate nay
   hủy mọi đơn DRAFT/PENDING_SIGNATURE/PENDING_APPROVAL/APPROVED của kỳ cùng
   transaction (DEC-04), kèm lý do; thư xếp hàng fail-closed khi resolve vì
   source đã CANCELLED.
4. **Response gia hạn thiếu người lập** — `RenewalResponse` bổ sung
   `createdBy` + `createdByMe` (Backend tính theo actor; luồng nền trả
   false), FE `RenewalView` nhận hai trường optional. Tên hiển thị
   member/role/tổ chức vẫn chưa có trong response gia hạn (xem mục 3).

Test bổ sung commit 6/6 (NOT_RUN):

- `StoreInvitationLifecycleDirectTest`: acceptStore trực tiếp (tạo kỳ, ACCEPTED,
  recompute identity), accept DECLINED bị chặn, revokeStore chỉ PENDING + rút
  mail, resendStore chặn DECLINED/REVOKED/cooldown, resend sau cooldown xoay
  generation, expireStore chỉ PENDING quá hạn.
- `InvitationRenewalMigrationPgTest`: schema V5_135 (last_sent_at hai bảng,
  group phone) và V5_136 (partial unique một đơn sống, APPLIED không còn
  trong tập sống) trên PostgreSQL QA; credential từ env
  `QA_CORE_DB_USER`/`QA_CORE_DB_PASSWORD`, thiếu env/DB thì tự skip.
- Gateway `SecurityConfigCsrfMatcherTest`: PATCH gia hạn cần CSRF; CORS cho
  PATCH + Idempotency-Key + X-Context-*/X-Merchant-Id/X-XSRF-TOKEN.

Đã có từ commit 1–5, không thêm trùng: ma trận mời 3 cấp
(`WorkingContextInvitationMatrixTest`), Phương án A GROUP mời Store B không
lấy role riêng Store A + capability đích (`InvitationRoleOptionATest`), chặn
hồi sinh/cooldown (`InvitationResendPolicyTest`), sửa kỳ chỉ rút ngắn/chặn
lách gia hạn, self/Owner, đổi role scope/PROTECTED, REFRESH không REVOKE
(`WorkingDirectoryMutationTest`, `InvitationRoleGrantClassificationTest`),
một đơn sống/sửa sau ký ký lại/kỳ null/terminate không gia hạn/member tự ký
không cần MEMBERSHIP_DIRECTORY/không tự duyệt (`WorkingRenewalContextTest`),
FE đổi workspace đóng modal/hủy fetch/keepNotice/màn hình ký
(`working-directory.page.spec.ts`, `working-renewal.page.spec.ts`).

## 3. Verification các điểm được giao

- **Store.version / evidence**: accept/reissue Store đối chiếu binding
  ID/version đóng băng + Store ACTIVE + timezone; `StoreQueryApi` không phơi
  `version` của Store trong summary nên evidence version Store (nếu proposal
  ghi) phụ thuộc verifier nội bộ — UAT cần kiểm tra sửa Store giữa chừng
  (đổi timezone/trạng thái) làm accept bị chặn. Không kết luận PASS.
- **V5_41**: bảng `member_working_renewal` + partial unique một đơn sống gồm
  cả APPLIED; V5_136 thay index loại APPLIED (terminal) để kỳ mới lập được
  đơn tiếp. REJECTED/CANCELLED không chặn. Migration additive, không sửa dữ
  liệu; nếu DB đã có hai đơn sống trùng working_id từ trước thì tạo index sẽ
  fail — kiểm tra trước khi restart (mục 5).
- **MemberWorkingWriteApiImpl ACTIVE**: đổi role yêu cầu Membership ACTIVE và
  kỳ chưa INACTIVE (bản cũ trong báo cáo Store ghi ngược INACTIVE — đã đính
  chính ở tài liệu workspace). Quyền quản lý dùng mã thật đã seed
  STAFF_MANAGE/MEMBER_MANAGE, gán role ROLE_ASSIGN; MEMBERSHIP_MANAGEMENT/
  MEMBERSHIP_TERMINATION/ROLE_ASSIGNMENT cũ không có seed, không dùng.
- **Gateway**: route `/api/v1/**` qua Gateway như các API hiện hữu; CSRF bắt
  buộc mutation, header XSRF `X-XSRF-TOKEN`; CORS PATCH + context/selector/
  Idempotency-Key sau sửa commit 6. Selector `X-Merchant-Id` chỉ là selector
  đích con của GROUP, facade đối chiếu với WorkingContext, lệch trả lỗi —
  Backend không tin selector client.
- **REFRESH vs REVOKE**: terminate/suspend/đổi role/áp dụng gia hạn enqueue
  REFRESH phiên cùng transaction, không REVOKE, để không đá phiên System
  Portal của cùng người (Gateway revoke xóa mọi phiên theo subject, không
  tách domain). Quyền bị chặn ở lần phân giải actor tiếp theo; JWT cũ còn
  hạn nhưng WorkingContext không còn phân giải được từ kỳ đã chấm dứt.
- **Permission grant MEMBERSHIP_REQUEST_APPROVAL chưa seed**: mã này còn trong
  FE `permissions.ts` và annotation approval của invitation, nhưng không có
  seed/grant thật tại HEAD; auto-approval và hàng chờ duyệt phụ thuộc workflow
  approval hiện hữu. Gia hạn không dùng mã này (STAFF_MANAGE/MEMBER_MANAGE).
  Không seed mã mới trong batch; cần Owner quyết định seed hay bỏ mã khỏi FE.
- **Capability Merchant độc lập**: Merchant không thuộc Group chưa có lựa chọn
  capability lưu trữ riêng; role có permission sales/inventory/finance có thể
  bị chặn khi mời/gán ở Merchant độc lập (giống giới hạn Customer Role đã
  ghi). UAT riêng cho Merchant độc lập, không coi là PASS.
- **Workflow approval merchant-centric**: approval request neo theo merchantId
  (GROUP có tenant `GROUP:<id>` riêng); mời đích Store của Merchant trong
  Group vẫn qua merchant của binding. Duyệt chéo Merchant/Store anh em bị
  chặn ở service; UAT kiểm tra approver thuộc nhánh khác không thấy/không
  duyệt được.
- **Response thiếu tên / createdByMe**: danh bạ có displayName/organizationName/
  roleName; response gia hạn thiếu tên member/role/tổ chức (FE hiển thị phạm
  vi + kỳ + ID rút gọn), commit 6 bổ sung createdBy/createdByMe. Bổ sung tên
  vào RenewalResponse là việc riêng nếu Owner yêu cầu, tránh N+1 khi làm.
- **Member hết hạn vào portal**: member INACTIVE/WORK_ENDED đọc được hộp thư
  gia hạn của mình và ký đơn còn sống (không cần MEMBERSHIP_DIRECTORY, đơn
  người khác 404 chung); admin lock/suspension chặn. Member hết hạn không
  phân giải được WorkingContext vận hành nên không vào được chức năng nghiệp
  vụ khác — UAT kiểm tra đăng nhập + chỉ thấy hộp thư gia hạn.

## 4. Checklist UAT local (Lê chạy, ghi kết quả từng mục)

Chuẩn bị: DB QA `127.0.0.1:55432/posadvance_core_qa_02`, Keycloak QA, Gateway,
Core, Merchant Portal; tài khoản GROUP owner, Merchant manager, Store manager,
member thường, member đã hết hạn; hai Store anh em A/B cùng Merchant, một
Merchant ngoài nhánh.

Mời theo WorkingContext:
- [ ] GROUP mời vào Group / Merchant con / Store con; không mời được Group khác, Merchant ngoài nhánh (lỗi không lộ tồn tại).
- [ ] MERCHANT mời Merchant / Store của mình; không mời lên Group, Store ngoài nhánh.
- [ ] STORE chỉ mời chính Store; Store anh em bị chặn dù cùng Merchant.
- [ ] GROUP mời Store B: role riêng của Store A không xuất hiện/không gán được (Phương án A); role pool chung gán được; role PROTECTED chỉ Owner đúng tổ chức.
- [ ] Thiếu MEMBERSHIP_INVITATION hoặc ROLE_ASSIGN: ẩn nút FE, gọi API trực tiếp 403.
- [ ] Người mời có quyền duyệt: auto-approval, mail gửi; không có: chờ duyệt, chưa có token/quyền; không có approver: fail-closed.
- [ ] Accept đúng email verified + token: tạo kỳ PENDING/WORKING đúng ngày; accept lại cùng người idempotent; người khác dùng token bị chặn.
- [ ] Accept sau khi binding/role/timezone/issuer thay đổi: bị chặn; invitation hết hạn không accept kể cả scheduler chưa chạy.
- [ ] Decline/revoke: token mất hiệu lực, mail rút; resend DECLINED/REVOKED/EXPIRED bị chặn, tạo mới được; resend PENDING trong 5 phút bị cooldown, sau 5 phút link cũ chết.
- [ ] Route cũ `/dashboard/staff/invitations` redirect về danh bạ; menu không còn hai mục mời.

Danh bạ kỳ:
- [ ] GROUP thấy cây con, MERCHANT thấy Merchant+Store, STORE chỉ chính Store; lọc cấp/tổ chức con trước phân trang, tìm kiếm đúng.
- [ ] Cột ngày bắt đầu/kết thúc/"Không thời hạn", trạng thái kỳ tách badge Membership; kỳ quá hạn chưa scheduler vẫn hiển thị hết hạn/cảnh báo.
- [ ] Sửa kỳ chỉ rút ngắn/timezone/kỳ PENDING kèm lý do; kéo dài hoặc bỏ ngày kết thúc bị chặn, hướng sang gia hạn.
- [ ] Đổi role: chỉ role gán được theo Phương án A, PROTECTED đúng Owner, không tự đổi role mình, không hạ Owner/cấp trên, version cũ 409 giữ form.
- [ ] Suspend/activate/terminate kèm lý do; quyền chặn ở request tiếp theo; phiên System Portal cùng người không bị đá (REFRESH).
- [ ] Đổi workspace giữa chừng: modal đóng, fetch cũ hủy, không rò dữ liệu context cũ, banner keepNotice không bị xóa.

Gia hạn:
- [ ] Lập đơn cho kỳ WORKING và kỳ đã hết hạn tự nhiên; kỳ null/terminate/PENDING bị chặn đúng thông báo.
- [ ] Một kỳ một đơn sống: lập trùng 409 mở đơn hiện hữu; đơn APPLIED/REJECTED/CANCELLED không chặn đơn mới cho kỳ mới.
- [ ] Gửi ký → member ký đúng revision (tick xác nhận + hash); sửa sau ký tăng revision, xóa chữ ký, phải ký lại; member từ chối kèm lý do.
- [ ] Quản lý trong nhánh duyệt/từ chối; người lập không tự duyệt (trừ DEC-03 quản lý cao nhất); duyệt chéo nhánh bị chặn.
- [ ] Hủy được DRAFT/PENDING_*/APPROVED chưa APPLIED kèm lý do; APPLIED không hủy.
- [ ] Terminate kỳ có đơn APPROVED: đơn chuyển CANCELLED, scheduler không áp dụng.
- [ ] Scheduler áp dụng đúng ngày: kỳ mới riêng, role giữ nguyên, kỳ cũ giữ lịch sử, không hồi tố quyền khoảng trống, REFRESH phiên.
- [ ] Member hết hạn đăng nhập chỉ vào hộp thư gia hạn, ký được đơn của mình, đơn người khác 404; member thường không cần quyền danh bạ.
- [ ] Đổi workspace ở màn hình ký: modal đóng, fetch hủy, không kẹt saving; 409 giữ tick/lý do và nạp revision mới.

Gateway/migration:
- [ ] Tạo lời mời qua Gateway không lỗi CORS preflight (Idempotency-Key); PATCH sửa gia hạn qua Gateway kèm XSRF thành công, thiếu XSRF bị chặn.
- [ ] Flyway áp V5_135/V5_136 sạch trên DB QA; restart Core lần hai không lỗi checksum; Pg test migration xanh khi đặt env QA.

## 5. Lệnh build/test/UAT local

```bash
# Kiểm tra trùng đơn sống trước khi V5_136 tạo index (phải rỗng)
psql "host=127.0.0.1 port=55432 dbname=posadvance_core_qa_02 user=<qa_user>" -c \
 "SELECT working_id, count(*) FROM membership_schema.member_working_renewal
   WHERE status IN ('DRAFT','PENDING_SIGNATURE','PENDING_APPROVAL','APPROVED')
   GROUP BY working_id HAVING count(*) > 1;"

# Backend Core: compile + test batch (tuần tự, RAM thấp)
cd PosAdvance/posadvance-platform
mvn -Dtest=WorkingContextInvitationMatrixTest,InvitationRoleOptionATest,InvitationResendPolicyTest,StoreInvitationLifecycleDirectTest,WorkingDirectoryMutationTest,WorkingRenewalContextTest,InvitationRoleGrantClassificationTest test
QA_CORE_DB_USER=<qa_user> QA_CORE_DB_PASSWORD=<qa_password> \
  mvn -Dtest=InvitationRenewalMigrationPgTest,GroupInvitationServicePgTest test
mvn clean test

# Gateway
cd ../GateWayFintech
mvn -Dtest=SecurityConfigCsrfMatcherTest test
mvn clean test

# Frontend Merchant Portal
cd ../../MerchantPosAdvanceUi
npm install
npx ng test --watch=false --include='**/working-directory.page.spec.ts' --include='**/working-renewal.page.spec.ts'
npx ng build

# Restart để Flyway áp V5_135/V5_136 rồi UAT theo mục 4:
# 1) dừng Core, 2) khởi động Core (Flyway migrate), kiểm tra log V5_135/V5_136,
# 3) khởi động Gateway, 4) ng serve Merchant Portal, đăng nhập từng vai trò.
```

Ghi kết quả UAT kèm SHA HEAD, số test, log Flyway; chỉ khi Lê xác nhận mới
chuyển trạng thái khỏi IMPLEMENTED_UNVERIFIED. Không merge/deploy trong batch.
