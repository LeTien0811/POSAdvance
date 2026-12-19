# Customer Role — trạng thái, kiểm chứng và checklist UAT

Cập nhật: 2026-12-19 (Commit 5). Kế hoạch gốc:
`KE_HOACH_CUSTOMER_ROLE.md` (bản làm việc của Owner, mục 9–11).

## Trạng thái triển khai

| Commit | Nội dung | SHA |
|---|---|---|
| 1 | `MEMBER_ROLE_READ/MANAGE`, migration `V5_133`, seed `V2_MERCHANT_OWNER`, khóa đường vòng `ROLE_MANAGEMENT` | `77f56f6` |
| 2 | Backend đọc theo WorkingContext, Option A visibility, anti-enumeration 404, holderCount theo context | `1ecd6f7` |
| 3 | Backend ghi stewardship, grant ceiling, kích hoạt lại, bảo toàn INACTIVE, cổng gán/lời mời/gia hạn | `e5ee614` |
| 4 | Merchant Portal trang Vai trò & Phân quyền theo WorkingContext | `e54705a` |
| 5 | Test ma trận + tài liệu/UAT (commit này) | xem HEAD nhánh `muse/system-roles-catalogue` |

Trạng thái: **IMPLEMENTED_UNVERIFIED** — Muse-side test **NOT_RUN**
(Maven/npm không chạy trong môi trường agent); chỉ chuyển VERIFIED sau khi
Owner chạy lệnh local bên dưới và UAT đạt. Chưa merge, chưa deploy.

Quyết định đã áp dụng theo kế hoạch mục 11 (Option A): Store/Merchant chỉ
sửa role do chính không gian mình tạo, role dùng chung pool sửa tại cấp sở
hữu; `MEMBER_ROLE_MANAGE` là PROTECTED; giữ song song
`ROLE_DIRECTORY/ROLE_MANAGEMENT` qua một đợt UAT; `ROLE_AUDIT_READ` giữ
riêng; mã bản sao Backend tự sinh `CUSTOM_<UUID>`, unique mã role toàn cục;
role mẫu `PRESET_*` vẫn gán trực tiếp được; seed `V2_MERCHANT_OWNER` đã làm
trong `V5_133`.

## Phạm vi Commit 5

- Backend unit `CustomerRoleManagementMatrixTest`: cô lập Store/Merchant
  trong pool Group (Option A), anti-enumeration 404 ở update/changeStatus,
  non-Owner chỉ có `ROLE_MANAGEMENT` cũ không cấp mới được
  `ROLE_MANAGEMENT` (chưa phân loại) hay `MEMBER_ROLE_MANAGE` (PROTECTED),
  Owner đúng tổ chức cấp được PROTECTED, kích hoạt lại role chứa PROTECTED
  bị chặn với non-Owner, bảo toàn link permission INACTIVE khi sửa metadata
  và kích hoạt lại, trùng mã lúc flush + sửa đồng thời đều 409, ngừng dùng
  không dependency/thiếu thay thế/holder ngoài context/dependency lời mời+
  gia hạn+legacy kèm breakdown/thay thế chuyển holder trong context,
  `transferMerchantRolesToGroup` chuyển pool + audit và chặn link legacy
  chưa đối soát.
- Backend unit `InvitationRoleGrantClassificationTest`: lời mời GROUP
  (tạo + chấp nhận cùng cổng classification, Owner Group khác bị chặn,
  role scope MERCHANT không mời vào GROUP, chưa phân loại/SERVICE_ONLY/
  SYSTEM_ONLY fail-closed), gia hạn giữ nguyên role không grandfather
  PROTECTED, cổng gán trực tiếp cùng ma trận, detail/history 404,
  search scope ngoài context trả trang rỗng. Commit này cũng sửa test cũ
  lệch constructor `BusinessRoleQueryApiImpl` và actor Owner thiếu
  `groupId` (verified-owner theo đúng tổ chức) — chỉ sửa test, không đổi
  hành vi production.
- Backend unit `MemberRoleImpactHolderCountTest`: guard IN rỗng kể cả
  entry null/blank, `Dependencies.hasAny` đủ bốn nguồn.
- PostgreSQL integration `CustomerRolePgTest` (DB tạm, biến `MB01_PG_*`,
  thiếu thì skip): migration `V5_133` trên schema tối thiểu — seed
  `MEMBER_ROLE_READ` REDELEGABLE / `MEMBER_ROLE_MANAGE` PROTECTED, hạ
  `ROLE_MANAGEMENT` REDELEGABLE xuống PROTECTED, seed `V2_MERCHANT_OWNER`,
  4 grant Owner ACTIVE, chạy lại idempotent; hai insert trùng mã role đồng
  thời chỉ một thắng; hai update cùng `expectedVersion` chỉ một thắng;
  `countRetirementDependencies`/`countHoldersInSpaces`/
  `currentWorkingRoleUses` trên dữ liệu thật gồm holder ngoài context,
  lời mời Group/Merchant/draft, gia hạn, link legacy và guard IN rỗng.
- Frontend `role-management.page.spec.ts` (bổ sung phần Commit 4 còn
  thiếu): context GROUP/MERCHANT và scope tạo được, quyền cũ
  `ROLE_DIRECTORY/ROLE_MANAGEMENT` trong chuyển đổi, role dùng chung
  ngoài stewardship chỉ xem/sao chép, kích hoạt lại không đòi thay thế,
  lỗi 409 trùng mã/version conflict/dependency hiển thị tiếng Việt, giữ
  form và nhả `saving`.
- Không migration mới (mới nhất vẫn `V5_133`), không đổi Gateway (route
  `/api/v1/business-roles` đã đi qua routing hiện hữu, không endpoint mới),
  không đổi hành vi production.

Ghi chú hành vi đã chốt ở Commit 3, kiểm chứng tại Commit 5:

- `transferMerchantRolesToGroup`: khi Merchant độc lập nâng cấp vào Group,
  toàn bộ role pool MERCHANT chuyển owner sang pool GROUP kèm audit
  `ROLE_OWNER_TRANSFER`; link legacy ACTIVE trỏ role ngoài pool chặn
  `409 ROLE_OWNER_RECONCILIATION_REQUIRED` để đối soát, không âm thầm
  làm chết role cũ.
- Gia hạn (renewal) giữ nguyên role **không grandfather** PROTECTED:
  `lockRenewalRole` áp cùng trần classification theo Owner đúng tổ chức
  của quản lý lập gia hạn; kích hoạt theo lịch sau đó chỉ kiểm tra trạng
  thái/pool vì quyết định grant đã qua cổng lập gia hạn.

## Lệnh chạy local (Owner)

Backend unit + toàn bộ test module (tuần tự, RAM thấp):

```bash
cd PosAdvance/posadvance-platform
mvn -Dtest=CustomerRoleManagementMatrixTest,InvitationRoleGrantClassificationTest,CustomerRoleVisibilityTest,MemberRoleImpactHolderCountTest test
mvn clean test
```

PostgreSQL integration (cần DB admin tạo được database tạm; không dùng DB
production/QA dùng chung vì test tự tạo và drop database tạm):

```bash
cd PosAdvance/posadvance-platform
MB01_PG_ADMIN_URL='jdbc:postgresql://127.0.0.1:55432/postgres' \
MB01_PG_USER='<user>' MB01_PG_PASSWORD='<password>' \
mvn -Dtest=CustomerRolePgTest test
```

Frontend Merchant Portal:

```bash
cd MerchantPosAdvanceUi
npm run test:merchant
npm run build:merchant
```

Kỳ vọng: backend `BUILD SUCCESS` không failure mới; `CustomerRolePgTest`
không bị skip khi đã đặt `MB01_PG_*`; FE test/build PASS. Gửi lại output
đầu tiên nếu có failure để sửa đúng nguyên nhân, không nới test.

## Checklist UAT của Owner

Chuẩn bị: tài khoản Owner, quản lý có `MEMBER_ROLE_MANAGE` (không phải
Owner), nhân viên chỉ `MEMBER_ROLE_READ`, nhân viên không có quyền role;
một Group có hai Merchant, mỗi Merchant có hai Store; một Merchant độc lập.

### Sau migration V5_133

- [ ] `MEMBER_ROLE_READ` = BUSINESS/REDELEGABLE/ACTIVE,
      `MEMBER_ROLE_MANAGE` = BUSINESS/PROTECTED/ACTIVE.
- [ ] `ROLE_MANAGEMENT` không còn REDELEGABLE.
- [ ] `GROUP_OWNER` và `V2_MERCHANT_OWNER` đều có grant ACTIVE cả hai mã.
- [ ] Phiên Owner đang đăng nhập nhận mã mới hay phải đăng nhập lại; ghi
      lại kết quả thực tế.
- [ ] Merchant độc lập tạo mới qua onboarding vào được trang role.

### Ba context GROUP / MERCHANT / STORE

- [ ] Menu Vai trò & Phân quyền hiện đúng context + quyền; không quyền
      thì ẩn menu, vào thẳng URL bị chặn.
- [ ] Chỉ READ: xem danh sách/chi tiết, không thấy nút ghi; nút Lịch sử
      chỉ hiện khi có `ROLE_AUDIT_READ`.
- [ ] GROUP thấy role mẫu + pool Group cả ba scope; MERCHANT thuộc Group
      chỉ thấy MERCHANT/STORE của pool Group; STORE chỉ thấy STORE.
- [ ] Tạo role ở từng context: `createdScope/createdSpaceId` đúng context,
      pool đúng (Group nếu thuộc Group, Merchant nếu độc lập).
- [ ] Sao chép role mẫu chứa PROTECTED/capability chưa chọn: quyền đó
      hiện trong modal kèm lý do tiếng Việt; non-Owner lưu không lách được.
- [ ] Sửa metadata role tự tạo: giữ nguyên tập quyền, kể cả PROTECTED/
      INACTIVE gắn sẵn, không sinh bản sao.
- [ ] Đổi tập quyền: tạo bản sao `CUSTOM_...`, banner báo nhân viên chưa
      được chuyển và không bị reload bảng xóa.
- [ ] Role dùng chung của cấp trên ở context dưới: chỉ Xem/Sao chép kèm
      lý do stewardship; Store A không sửa được role Store B tạo;
      Merchant A không sửa/ngừng dùng role dùng chung đang có người ở
      Merchant B, `holderCount` không lộ số holder ngoài context.
- [ ] Ngừng dùng role còn người giữ: bắt chọn thay thế cùng scope/ACTIVE/
      cùng pool; còn lời mời/gia hạn tham chiếu thì bị chặn kèm lý do.
- [ ] Kích hoạt lại role INACTIVE chứa PROTECTED: non-Owner bị chặn,
      Owner đúng tổ chức làm được.
- [ ] Tạo trùng mã role (kể cả mã role mẫu) nhận 409 thông điệp rõ,
      không lộ tổ chức sở hữu mã.
- [ ] Hai phiên sửa cùng một role: phiên lưu sau nhận 409 version conflict.
- [ ] Đổi workspace GROUP -> MERCHANT -> STORE giữa chừng: modal đóng,
      bộ lọc/form reset, không còn dữ liệu context cũ, không kẹt nút lưu.
- [ ] Thử roleId của tổ chức khác trên URL chi tiết/lịch sử: 404 như
      không tồn tại.

### Lời mời, gán role, gia hạn

- [ ] Lời mời GROUP với role chứa PROTECTED: quản lý không phải Owner bị
      chặn khi tạo; Owner Group mời được; Owner Group khác không mời được.
- [ ] Lời mời đã tạo, sau đó role bị gắn thêm PROTECTED: chấp nhận lời
      mời bị chặn lại, không dùng snapshot cũ.
- [ ] Gán role chứa PROTECTED/SERVICE_ONLY/chưa phân loại qua màn hình
      nhân sự: cùng kết quả chặn như lời mời.
- [ ] Gia hạn giữ nguyên role chứa PROTECTED do quản lý không phải Owner
      lập: bị chặn; Owner lập được.
- [ ] Role mẫu `PRESET_*` vẫn gán trực tiếp được như hiện trạng đã chốt.

### Nâng cấp Merchant vào Group

- [ ] Merchant độc lập có role tùy chỉnh, nâng cấp vào Group: role cũ
      chuyển sang pool Group, vẫn thấy/sửa được tại context GROUP,
      assignment hiện hữu không mất.
- [ ] Nếu có link role legacy không thuộc pool Merchant: nâng cấp bị
      chặn 409 đối soát thay vì âm thầm bỏ role.

## Ngoài phạm vi / còn lại

- Gỡ `ROLE_DIRECTORY/ROLE_MANAGEMENT` khỏi trang role: PR dọn dẹp riêng
  sau UAT, khi truy vấn DB xác nhận không còn role Customer ACTIVE chỉ
  giữ mã cũ mà thiếu mã mới.
- Capability cho Merchant độc lập (không có Group để chọn capability):
  hiện fail-closed với permission thuộc capability; cần quyết định +
  nơi lưu riêng nếu muốn mở.
- Notion module 07 AUTH-01..AUTH-11: cập nhật trạng thái Commit 5 kèm
  SHA sau khi push; nếu connector không ghi được thì ghi PENDING tại đây
  và báo Owner.
