# 07 — Authorization | Role & Permission

## Delta nghiệp vụ nền tảng — 12/12/2026

Quy tắc hiện hành nằm trực tiếp trong các mục nghiệp vụ bên dưới. Trang 00 chỉ là bản lưu truy vết, không phải tài liệu bắt buộc đọc kèm. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN.

## Tiến độ module — 11/12/2026

**PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

| Phân loại | Số hiệu Use Case trong module |
| --- | --- |
| 🟢 SOURCE_REPORTED — có luồng source chính | 07 |
| 🟡 PARTIAL / REVIEW_REQUIRED — còn thiếu hoặc cần đối chiếu | 01, 02, 03, 04, 05, 06, 09 |
| 🟠 CHANGE_REQUIRED — cần triển khai theo quyết định mới | 08, 10 |

Authority hiện hành đọc Work canonical theo báo cáo; review role/permission seed, immutable set, dependency retirement, lock ordering và caller. DEC-01/02 bổ sung quyền quản trị hệ thống và đình chỉ toàn nhánh Group; không bypass tenant isolation. Delegation đúng scope/policy, không yêu cầu actor sở hữu Permission được cấp, nhưng phải ngăn nâng quyền gián tiếp.

Từng trang Use Case bên dưới đã được đánh dấu riêng. Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md). Không phải xác minh source độc lập hay nghiệm thu. Quyết định Owner 11/12 ưu tiên hơn baseline cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

## 1. Mục đích và phạm vi

Role Pool chung cấp tổ chức cao nhất; Permission và kiểm tra actor/resource.

**Trạng thái:** thiết kế nghiệp vụ thống nhất ngày 10/12/2026; field, API, HTTP/error code là đặc tả đề xuất, chưa đối chiếu source/database.

## 2. Business Rules

Initial Role dùng chung theo scope; tập Permission Role đã phát hành bất biến, tùy chỉnh tạo bản sao theo scope actor, Role Pool thuộc Group từ onboarding mới, dùng chung trong tổ chức nếu phù hợp. Không RoleMerchantAssignment. Chỉ thay đổi Role/Permission/phạm vi làm việc có kế hoạch khi Member bị ảnh hưởng INACTIVE; nếu Role chung, kiểm tra toàn bộ nhân viên chịu tác động. Khóa an toàn trước đổi; Role cũ chỉ inactive sau xử lý phụ thuộc. Không tự động chuyển nhân viên khi sao chép. Không áp dụng INACTIVE cho cập nhật liên hệ hoặc mặc nhiên cho đổi Capability Group; khóa khẩn cấp không trì hoãn, không tự mở khóa hạn chế độc lập.

Backend phân giải View/Action dựa trên identity, WorkingContext, Permission, scope, Capability Group và readiness. UI vận hành không nhận danh sách mã Permission, không dùng View/Action làm bằng chứng quyền. Quản trị Role chỉ hiển thị tên/mô tả quyền được phép quản lý, không code/id nội bộ; tham chiếu lựa chọn cần khảo sát kỹ thuật. Backend kiểm tra quyền cấp và scope; không dùng tên hiển thị làm khóa. Bật Capability không tự cấp Permission, có Permission không đủ nếu chức năng chưa sẵn sàng. Khi workspace/quyền/cấu hình đổi, UI lấy lại View; backend kiểm tra độc lập tại mỗi thao tác, không tin cache hoặc dữ liệu client. Giữ delegation và immutable permission set, không làm lại RBAC.

## 3. Entity và trường dữ liệu

| Entity | Field và kiểu logic |
| --- | --- |
| Role | roleId,roleCode,roleName,description:String; initialRole:Boolean; sourceRoleId:String nullable; roleScope:SYSTEM/GROUP/MERCHANT/STORE; ownerScope:SYSTEM/GROUP/MERCHANT; ownerId:String nullable SYSTEM; createdScope:Enum; createdSpaceId,createdBy,updatedBy:String; status:ACTIVE/INACTIVE; createdAt,updatedAt:Instant; version:Long |
| Permission | permissionId,permissionCode,name,description:String; permissionScope:SYSTEM/GROUP/MERCHANT/STORE; status:ACTIVE/INACTIVE; version:Long |
| RolePermissionAssignment | assignmentId,roleId,permissionId:String; status:ACTIVE/INACTIVE; createdAt:Instant |

ID, nullability, FK, unique index và enum vật lý cần review migration. Scope + ID phải xác minh thực thể thật, không tin client.

### Data dictionary — chi tiết từng field

Các kiểu, độ dài, nullable, default, FK và unique constraint ngoài phần đã nêu là ứng viên cần xác minh; không coi là schema vật lý.

### Role

| Field | Kiểu logic / ràng buộc |
| --- | --- |
| `roleId` | String |
| `roleCode` | String |
| `roleName` | String |
| `description` | String |
| `initialRole` | Boolean |
| `sourceRoleId` | String nullable |
| `roleScope` | SYSTEM/GROUP/MERCHANT/STORE |
| `ownerScope` | SYSTEM/GROUP/MERCHANT |
| `ownerId` | String nullable SYSTEM |
| `createdScope` | Enum |
| `createdSpaceId` | String |
| `createdBy` | String |
| `updatedBy` | String |
| `status` | ACTIVE/INACTIVE |
| `createdAt` | Instant |
| `updatedAt` | Instant |
| `version` | Long |

### Permission

| Field | Kiểu logic / ràng buộc |
| --- | --- |
| `permissionId` | String |
| `permissionCode` | String |
| `name` | String |
| `description` | String |
| `permissionScope` | SYSTEM/GROUP/MERCHANT/STORE |
| `status` | ACTIVE/INACTIVE |
| `version` | Long |

### RolePermissionAssignment

| Field | Kiểu logic / ràng buộc |
| --- | --- |
| `assignmentId` | String |
| `roleId` | String |
| `permissionId` | String |
| `status` | ACTIVE/INACTIVE |
| `createdAt` | Instant |

## 4. Thành phần phụ thuộc

Membership, Group, Merchant, Store, Workflow, Keycloak. Giao tiếp qua module API; không ghi bảng module khác trực tiếp.

## 5. Danh mục lỗi đề xuất

| Error code | HTTP |
| --- | --- |
| ROLE_NOT_FOUND | 404 |
| ROLE_INVALID | 409 |
| PERMISSION_DENIED | 403 |
| OUT_OF_BRANCH | 403 |
| ROLE_IN_USE | 409 |
| MEMBER_MUST_BE_INACTIVE | 409 |
| PERMISSION_ESCALATION | 403 |
| ROLE_IMMUTABLE | 409 |

Lỗi chuẩn: ErrorResponse(code:String, message:String, traceId:String, details:Map tùy chọn). Không lộ dữ liệu ngoài nhánh.

## 6. Use Case

Các trang con bên dưới là đặc tả chức năng theo 9 mục: mục đích, ví dụ, luồng, rules, entity, API, DTO, service/repository, ngoại lệ và kiểm thử. API/DTO là contract ứng viên; không phải source đã kiểm chứng.

[AUTH-01 — Tạo Role riêng](07%20%E2%80%94%20Authorization%20Role%20&%20Permission/AUTH-01%20%E2%80%94%20T%E1%BA%A1o%20Role%20ri%C3%AAng%20432185022afc81b5ae00db7fdd673b95.md)

[AUTH-02 — Sao chép và tùy chỉnh Role](07%20%E2%80%94%20Authorization%20Role%20&%20Permission/AUTH-02%20%E2%80%94%20Sao%20ch%C3%A9p%20v%C3%A0%20t%C3%B9y%20ch%E1%BB%89nh%20Role%20432185022afc81e28145d60e33516d3b.md)

[AUTH-03 — Danh sách, chi tiết và Role có thể gán](07%20%E2%80%94%20Authorization%20Role%20&%20Permission/AUTH-03%20%E2%80%94%20Danh%20s%C3%A1ch,%20chi%20ti%E1%BA%BFt%20v%C3%A0%20Role%20c%C3%B3%20th%E1%BB%83%20g%C3%A1n%20432185022afc817b89f9c42c4c366e0b.md)

[AUTH-04 — Cập nhật metadata Role](07%20%E2%80%94%20Authorization%20Role%20&%20Permission/AUTH-04%20%E2%80%94%20C%E1%BA%ADp%20nh%E1%BA%ADt%20metadata%20Role%20432185022afc815fae70c02c3c738bfa.md)

[AUTH-05 — Thống kê tác động và chuẩn bị thay Role](07%20%E2%80%94%20Authorization%20Role%20&%20Permission/AUTH-05%20%E2%80%94%20Th%E1%BB%91ng%20k%C3%AA%20t%C3%A1c%20%C4%91%E1%BB%99ng%20v%C3%A0%20chu%E1%BA%A9n%20b%E1%BB%8B%20thay%20Role%20432185022afc81ec95a1dd70ccaac3bd.md)

[AUTH-06 — Vô hiệu hóa hoặc kích hoạt Role](07%20%E2%80%94%20Authorization%20Role%20&%20Permission/AUTH-06%20%E2%80%94%20V%C3%B4%20hi%E1%BB%87u%20h%C3%B3a%20ho%E1%BA%B7c%20k%C3%ADch%20ho%E1%BA%A1t%20Role%20432185022afc81dd81adf6abf521d41d.md)

[AUTH-07 — [SUPERSEDED] Chuyển ownership Role khi nâng cấp Group (lịch sử)](07%20%E2%80%94%20Authorization%20Role%20&%20Permission/AUTH-07%20%E2%80%94%20%5BSUPERSEDED%5D%20Chuy%E1%BB%83n%20ownership%20Role%20khi%20n%20432185022afc81a2b671d2be51a4bff3.md)

[AUTH-08 — Permission directory và quản trị hệ thống](07%20%E2%80%94%20Authorization%20Role%20&%20Permission/AUTH-08%20%E2%80%94%20Permission%20directory%20v%C3%A0%20qu%E1%BA%A3n%20tr%E1%BB%8B%20h%E1%BB%87%20th%E1%BB%91n%20432185022afc815f8a6cd262c631cbd0.md)

[AUTH-09 — RolePermissionAssignment — liên kết bất biến](07%20%E2%80%94%20Authorization%20Role%20&%20Permission/AUTH-09%20%E2%80%94%20RolePermissionAssignment%20%E2%80%94%20li%C3%AAn%20k%E1%BA%BFt%20b%E1%BA%A5t%20%20432185022afc81e88215ffa4dcde9d1e.md)

[AUTH-10 — Authorization Decision và lockAndAuthorize](07%20%E2%80%94%20Authorization%20Role%20&%20Permission/AUTH-10%20%E2%80%94%20Authorization%20Decision%20v%C3%A0%20lockAndAuthori%20432185022afc812a981fe28aee6b8952.md)

[AUTH-11 — Phân giải View và Action](07%20%E2%80%94%20Authorization%20Role%20&%20Permission/AUTH-11%20%E2%80%94%20Ph%C3%A2n%20gi%E1%BA%A3i%20View%20v%C3%A0%20Action%20433185022afc81228b62e466f591c3f0.md)
## Bổ sung IAM-RBAC-02 ngày 13/12/2026

**APPROVED — IMPLEMENTATION_PENDING.** D04/D05/D06/D08. Core role/permission/ownership và delegation ceiling authoritative. Review vocabulary theo use case và consumer; bảo toàn role thuế/mapping legacy. Identity classification và System gate không thay command authorization.

[Quyết định D01–D08](../../../../../../06_TASK_MANAGEMENT/TASK_REPORTS/IAM-RBAC-02/01_APPROVED_OWNER_DECISIONS.md)
