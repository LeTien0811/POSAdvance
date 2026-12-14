# 01 — Membership | Member & WorkingContext

## Delta nghiệp vụ nền tảng — 12/12/2026

Quy tắc hiện hành nằm trực tiếp trong các mục nghiệp vụ bên dưới. Trang 00 chỉ là bản lưu truy vết; không phải nguồn ưu tiên hoặc tài liệu bắt buộc đọc kèm. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN.

## Tiến độ module — 11/12/2026

**PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

| Phân loại | Số hiệu Use Case trong module |
| --- | --- |
| 🟢 SOURCE_REPORTED — có luồng source chính | 04, 06, 07, 08, 10 |
| 🟡 PARTIAL / REVIEW_REQUIRED — còn thiếu hoặc cần đối chiếu | 01, 02, 03, 11, 12, 13, 14 |
| 🟠 CHANGE_REQUIRED — cần triển khai theo quyết định mới | 05, 09 |

DEC-02: đình chỉ truy cập toàn nhánh khi Group INACTIVE; giữ kỳ làm việc/lịch sử và lý do hạn chế riêng. Một slot PENDING hoặc WORKING; Store Manager là STAFF. Cần review recovery, caller, bulk operations và lịch sử.

Từng trang Use Case bên dưới đã được đánh dấu riêng. Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md). Không phải xác minh source độc lập hay nghiệm thu. Quyết định Owner 11/12 ưu tiên hơn baseline cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

## 1. Mục đích và phạm vi

Danh tính, getMe, công việc, lịch sử, khóa tài khoản và vòng đời.

**Trạng thái:** thiết kế nghiệp vụ thống nhất ngày 10/12/2026; field, API, HTTP/error code là đặc tả đề xuất, chưa đối chiếu source/database.

## 2. Business Rules

Không dùng ba MemberAssignment, MemberRoleAssignment hay WorkTerm. Giữ Context cũ INACTIVE, kỳ gia hạn tạo ID mới. Tối đa một slot PENDING hoặc WORKING. Khóa Member không kết thúc công việc. History append-only cùng transaction.

Setup Wizard tạo Group, Merchant, Store và Owner cấp Group ngay từ đầu; không bắt upgrade khi thêm Merchant. Hồ sơ cơ bản cần tên/email xác thực, điện thoại tùy chọn, dữ liệu chuyên biệt bổ sung theo chức năng. Chọn ít nhất một nhu cầu và một chức năng sẵn sàng; phần nâng cao chưa setup không có hiệu lực. Rollback toàn bộ thay đổi DB nếu setup lỗi, giữ draft UI và retry chống trùng. getMe không tự tạo Member, điều hướng Overview, tự chọn duy nhất Merchant/Store hợp lệ; quyền quản trị Group không bắt buộc Store. Thay đổi quản trị Role/Permission/phạm vi làm việc yêu cầu Member INACTIVE trước khi thực hiện; kiểm tra mọi người chịu ảnh hưởng, không áp dụng cho cập nhật liên hệ thông thường; khóa khẩn cấp không trì hoãn. Giữ các quy tắc Invitation/Renewal hiện hành. MEM-07 không còn thuộc luồng onboarding mới; lưu truy vết, khảo sát legacy trước khi quyết định kỹ thuật.

## 3. Entity và trường dữ liệu

| Entity | Field và kiểu logic |
| --- | --- |
| Member | memberId:String PK; uuid:String unique (Keycloak subject); fullName,email,phone:String; status:ACTIVE/INACTIVE; createdAt,updatedAt:Instant; version:Long |
| MemberWorkingContext | workingId:String PK; memberId:String FK; workingSpaceId:String; scope:GROUP/MERCHANT/STORE; memberType:OWNER/STAFF; roleId:String; workingStart,workingEnd:LocalDate (end nullable); timezone:String; workingStatus:PENDING/WORKING/INACTIVE; inactiveReason:String đề xuất; assignedBy,updatedBy:String; createdAt,updatedAt,endedAt:Instant; version:Long |
| MemberWorkingHistory | historyId:String PK; workingId,memberId,workingSpaceId:String; scope:Enum; action:Enum; beforeSnapshot,afterSnapshot:JSONB; changedBy:String; changedAt:Instant; reason:String; revision:Long |

ID, nullability, FK, unique index và enum vật lý cần review migration. Scope + ID phải xác minh thực thể thật, không tin client.

### Data dictionary — chi tiết từng field

Các kiểu, độ dài, nullable, default, FK và unique constraint ngoài phần đã nêu là ứng viên cần xác minh; không coi là schema vật lý.

### Member

| Field | Kiểu logic / ràng buộc |
| --- | --- |
| `memberId` | String PK |
| `uuid` | String unique (Keycloak subject) |
| `fullName` | String |
| firstName | String |
| giveName | String |
| `email` | String |
| `phone` | String |
| `status` | ACTIVE/INACTIVE |
| `createdAt` | Instant |
| `updatedAt` | Instant |
| `version` | Long |

### MemberWorkingContext

| Field | Kiểu logic / ràng buộc |
| --- | --- |
| `workingId` | String PK |
| `memberId` | String FK |
| `workingSpaceId` | String |
| `scope` | GROUP/MERCHANT/STORE |
| `memberType` | OWNER/STAFF |
| `roleId` | String |
| `workingStart` | LocalDate (end nullable) |
| `workingEnd` | LocalDate (end nullable) |
| `timezone` | String |
| `workingStatus` | PENDING/WORKING/INACTIVE |
| `inactiveReason` | String đề xuất |
| `assignedBy` | String |
| `updatedBy` | String |
| `createdAt` | Instant |
| `updatedAt` | Instant |
| `endedAt` | Instant |
| `version` | Long |

### MemberWorkingHistory

| Field | Kiểu logic / ràng buộc |
| --- | --- |
| `historyId` | String PK |
| `workingId` | String |
| `memberId` | String |
| `workingSpaceId` | String |
| `scope` | Enum |
| `action` | Enum |
| `beforeSnapshot` | JSONB |
| `afterSnapshot` | JSONB |
| `changedBy` | String |
| `changedAt` | Instant |
| `reason` | String |
| `revision` | Long |

## 4. Thành phần phụ thuộc

Keycloak, Authorization, Group, Merchant, Store, Invitation, Renewal, Notification. Giao tiếp qua module API; không ghi bảng module khác trực tiếp.

## 5. Danh mục lỗi đề xuất

| Error code | HTTP |
| --- | --- |
| ACCOUNT_RESTRICTED | 403 |
| WORKING_CONFLICT | 409 |
| WORKING_NOT_STARTED | 403 |
| WORKING_EXPIRED | 403 |
| ROLE_INVALID | 409 |
| OUT_OF_BRANCH | 403 |
| MEMBER_NOT_FOUND | 404 |

Lỗi chuẩn: ErrorResponse(code:String, message:String, traceId:String, details:Map tùy chọn). Không lộ dữ liệu ngoài nhánh.

## 6. Use Case

Các trang con bên dưới là đặc tả chức năng theo 9 mục: mục đích, ví dụ, luồng, rules, entity, API, DTO, service/repository, ngoại lệ và kiểm thử. API/DTO là contract ứng viên; không phải source đã kiểm chứng.

[MEM-01 — getMe — xác minh danh tính và điều hướng](01%20%E2%80%94%20Membership%20Member%20&%20WorkingContext/MEM-01%20%E2%80%94%20getMe%20%E2%80%94%20x%C3%A1c%20minh%20danh%20t%C3%ADnh%20v%C3%A0%20%C4%91i%E1%BB%81u%20h%C6%B0%E1%BB%9Bng%20432185022afc81188af2d6dbdb77f3e2.md)

[MEM-02 — Tạo Member](01%20%E2%80%94%20Membership%20Member%20&%20WorkingContext/MEM-02%20%E2%80%94%20T%E1%BA%A1o%20Member%20432185022afc819db7e1e19e8ee1bc23.md)

[MEM-03 — Cập nhật hồ sơ Member](01%20%E2%80%94%20Membership%20Member%20&%20WorkingContext/MEM-03%20%E2%80%94%20C%E1%BA%ADp%20nh%E1%BA%ADt%20h%E1%BB%93%20s%C6%A1%20Member%20432185022afc81c3b196ef2ef75abf53.md)

[MEM-04 — Xem chi tiết và truy vấn Member](01%20%E2%80%94%20Membership%20Member%20&%20WorkingContext/MEM-04%20%E2%80%94%20Xem%20chi%20ti%E1%BA%BFt%20v%C3%A0%20truy%20v%E1%BA%A5n%20Member%20432185022afc8155b1bef83562d2b822.md)

[MEM-05 — Khóa và mở khóa Member cá nhân/hàng loạt](01%20%E2%80%94%20Membership%20Member%20&%20WorkingContext/MEM-05%20%E2%80%94%20Kh%C3%B3a%20v%C3%A0%20m%E1%BB%9F%20kh%C3%B3a%20Member%20c%C3%A1%20nh%C3%A2n%20h%C3%A0ng%20lo%E1%BA%A1t%20432185022afc81e4aacdf845c861a191.md)

[MEM-06 — Setup Wizard — khởi tạo doanh nghiệp](01%20%E2%80%94%20Membership%20Member%20&%20WorkingContext/MEM-06%20%E2%80%94%20Setup%20Wizard%20%E2%80%94%20kh%E1%BB%9Fi%20t%E1%BA%A1o%20doanh%20nghi%E1%BB%87p%20432185022afc81b387fdd503b048f8de.md)

[MEM-07 — [SUPERSEDED] Nâng cấp Owner lên Group (lịch sử)](01%20%E2%80%94%20Membership%20Member%20&%20WorkingContext/MEM-07%20%E2%80%94%20%5BSUPERSEDED%5D%20N%C3%A2ng%20c%E1%BA%A5p%20Owner%20l%C3%AAn%20Group%20(l%E1%BB%8B%20432185022afc813a8d55d7bcc0846f1c.md)

[MEM-08 — joinWorking — tiếp nhận công việc](01%20%E2%80%94%20Membership%20Member%20&%20WorkingContext/MEM-08%20%E2%80%94%20joinWorking%20%E2%80%94%20ti%E1%BA%BFp%20nh%E1%BA%ADn%20c%C3%B4ng%20vi%E1%BB%87c%20432185022afc8171932feaca125f3d10.md)

[MEM-09 — activateWorking — kích hoạt đến hạn](01%20%E2%80%94%20Membership%20Member%20&%20WorkingContext/MEM-09%20%E2%80%94%20activateWorking%20%E2%80%94%20k%C3%ADch%20ho%E1%BA%A1t%20%C4%91%E1%BA%BFn%20h%E1%BA%A1n%20432185022afc811bb0cbdebe96f127a6.md)

[MEM-10 — Kết thúc và hết hạn công việc](01%20%E2%80%94%20Membership%20Member%20&%20WorkingContext/MEM-10%20%E2%80%94%20K%E1%BA%BFt%20th%C3%BAc%20v%C3%A0%20h%E1%BA%BFt%20h%E1%BA%A1n%20c%C3%B4ng%20vi%E1%BB%87c%20432185022afc8109ae47cdb29647611e.md)

[MEM-11 — Thay đổi Role cá nhân/hàng loạt](01%20%E2%80%94%20Membership%20Member%20&%20WorkingContext/MEM-11%20%E2%80%94%20Thay%20%C4%91%E1%BB%95i%20Role%20c%C3%A1%20nh%C3%A2n%20h%C3%A0ng%20lo%E1%BA%A1t%20432185022afc8137a9f2c62945b7d2cf.md)

[MEM-12 — Cập nhật thời gian làm việc](01%20%E2%80%94%20Membership%20Member%20&%20WorkingContext/MEM-12%20%E2%80%94%20C%E1%BA%ADp%20nh%E1%BA%ADt%20th%E1%BB%9Di%20gian%20l%C3%A0m%20vi%E1%BB%87c%20432185022afc8134b1c9ea8ec28169c0.md)

[MEM-13 — Danh sách công việc và chi tiết Context](01%20%E2%80%94%20Membership%20Member%20&%20WorkingContext/MEM-13%20%E2%80%94%20Danh%20s%C3%A1ch%20c%C3%B4ng%20vi%E1%BB%87c%20v%C3%A0%20chi%20ti%E1%BA%BFt%20Context%20432185022afc8132a7d3c9c10d9f6322.md)

[MEM-14 — Lịch sử làm việc](01%20%E2%80%94%20Membership%20Member%20&%20WorkingContext/MEM-14%20%E2%80%94%20L%E1%BB%8Bch%20s%E1%BB%AD%20l%C3%A0m%20vi%E1%BB%87c%20432185022afc812bbeccde322bdfa5b3.md)
## Bổ sung IAM-RBAC-02 ngày 13/12/2026

**APPROVED — IMPLEMENTATION_PENDING.** D01/D03/D06/D08. Registration và email verification không cấp business entitlement. Group-first tạo work khi commit thành công; giữ invariant một current work, phân giải Core quyền thật; Business và System context tách riêng.

[Quyết định D01–D08](../../../../../../06_TASK_MANAGEMENT/TASK_REPORTS/IAM-RBAC-02/01_APPROVED_OWNER_DECISIONS.md)
