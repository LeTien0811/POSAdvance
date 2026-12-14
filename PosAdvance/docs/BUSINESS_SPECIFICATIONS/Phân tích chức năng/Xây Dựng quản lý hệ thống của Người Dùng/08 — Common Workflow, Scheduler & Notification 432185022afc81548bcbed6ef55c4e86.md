# 08 — Common | Workflow, Scheduler & Notification

## Quyết định Owner bổ sung — 11/12/2026

DEC-01/02: chỉ System Manager đủ thẩm quyền gỡ đình chỉ do System Manager thực hiện; Owner không bypass. DEC-03 đã duyệt ngoại lệ reviewer cấp cao nhất. DEC-04 ưu tiên thu hồi thông báo cũ thay gửi email hủy; hủy outbox chưa gửi, kiểm tra provider recall thực tế, vô hiệu hóa link/token nếu có và đối soát UNKNOWN. SMTP không bảo đảm recall thư đã tiếp nhận; fallback chưa chốt. Không chờ provider để commit CANCELLED. Trạng thái source không đổi.

## Tiến độ module — 11/12/2026

**PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

| Phân loại | Số hiệu Use Case trong module |
| --- | --- |
| 🟢 SOURCE_REPORTED — có luồng source chính | — |
| 🟡 PARTIAL / REVIEW_REQUIRED — còn thiếu hoặc cần đối chiếu | 06 |
| 🟠 CHANGE_REQUIRED — cần triển khai theo quyết định mới | 01, 02, 03, 04, 05, 07 |

Đã có Workflow/Notification/Scheduler Group và fence. DEC-01/02 cần ngừng hoạt động và truy cập của toàn nhánh, recovery đúng quyền; DEC-03 cần xử lý reviewer cấp cao nhất; DEC-04 cần hủy APPROVED trước APPLIED và email kèm lý do, chống replay/race. Review retry, IAM, transaction và provider.

Từng trang Use Case bên dưới đã được đánh dấu riêng. Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md). Không phải xác minh source độc lập hay nghiệm thu. Quyết định Owner 11/12 ưu tiên hơn baseline cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

## 1. Mục đích và phạm vi

Điều phối liên module; không tạo lại infrastructure hiện có.

**Trạng thái:** thiết kế nghiệp vụ thống nhất ngày 10/12/2026; field, API, HTTP/error code là đặc tả đề xuất, chưa đối chiếu source/database.

## 2. Business Rules

Scope + Permission + nhánh tổ chức cùng thỏa. Scheduler 00:00 theo timezone, catch-up và idempotency; kiểm tra thời hạn tại Authorization độc lập Scheduler. Mốc 70% theo ngày lịch; email riêng Member và tổng hợp mỗi quản lý đủ quyền cùng nhánh, chống spam. Transaction và identity fence bảo vệ thay đổi.

## 3. Entity và trường dữ liệu

| Entity | Field và kiểu logic |
| --- | --- |
| Không thêm Entity cốt lõi đã chốt | Workflow/Audit/Outbox/NotificationDelivery: tái sử dụng contract hiện có, schema chưa xác minh |

ID, nullability, FK, unique index và enum vật lý cần review migration. Scope + ID phải xác minh thực thể thật, không tin client.

## 4. Thành phần phụ thuộc

Membership, Authorization, Merchant, Store, Group, Notification, Workflow, Keycloak. Giao tiếp qua module API; không ghi bảng module khác trực tiếp.

## 5. Danh mục lỗi đề xuất

| Error code | HTTP |
| --- | --- |
| CONCURRENT_MODIFICATION | 409 |
| DEPENDENCY_UNAVAILABLE | 503 |
| OUT_OF_BRANCH | 403 |
| PERMISSION_DENIED | 403 |
| VALIDATION_ERROR | 400 |

Lỗi chuẩn: ErrorResponse(code:String, message:String, traceId:String, details:Map tùy chọn). Không lộ dữ liệu ngoài nhánh.

## 6. Use Case

Các trang con bên dưới là đặc tả chức năng theo 9 mục: mục đích, ví dụ, luồng, rules, entity, API, DTO, service/repository, ngoại lệ và kiểm thử. API/DTO là contract ứng viên; không phải source đã kiểm chứng.

[COM-01 — Xác định nhánh quản lý](08%20%E2%80%94%20Common%20Workflow,%20Scheduler%20&%20Notification/COM-01%20%E2%80%94%20X%C3%A1c%20%C4%91%E1%BB%8Bnh%20nh%C3%A1nh%20qu%E1%BA%A3n%20l%C3%BD%20432185022afc81d58be1d65a0b0d4643.md)

[COM-02 — Scheduler kích hoạt công việc](08%20%E2%80%94%20Common%20Workflow,%20Scheduler%20&%20Notification/COM-02%20%E2%80%94%20Scheduler%20k%C3%ADch%20ho%E1%BA%A1t%20c%C3%B4ng%20vi%E1%BB%87c%20432185022afc814499c7d619273bbe2a.md)

[COM-03 — Scheduler hết hạn và áp dụng gia hạn](08%20%E2%80%94%20Common%20Workflow,%20Scheduler%20&%20Notification/COM-03%20%E2%80%94%20Scheduler%20h%E1%BA%BFt%20h%E1%BA%A1n%20v%C3%A0%20%C3%A1p%20d%E1%BB%A5ng%20gia%20h%E1%BA%A1n%20432185022afc8169ba9fd6d9a1c0607e.md)

[COM-04 — Thông báo 70% và email tổng hợp](08%20%E2%80%94%20Common%20Workflow,%20Scheduler%20&%20Notification/COM-04%20%E2%80%94%20Th%C3%B4ng%20b%C3%A1o%2070%25%20v%C3%A0%20email%20t%E1%BB%95ng%20h%E1%BB%A3p%20432185022afc8182b91fd2be97c567b2.md)

[COM-05 — Điều phối Workflow ký và duyệt](08%20%E2%80%94%20Common%20Workflow,%20Scheduler%20&%20Notification/COM-05%20%E2%80%94%20%C4%90i%E1%BB%81u%20ph%E1%BB%91i%20Workflow%20k%C3%BD%20v%C3%A0%20duy%E1%BB%87t%20432185022afc81608704f2888d1fdb0a.md)

[COM-06 — Khóa an toàn, transaction và retry](08%20%E2%80%94%20Common%20Workflow,%20Scheduler%20&%20Notification/COM-06%20%E2%80%94%20Kh%C3%B3a%20an%20to%C3%A0n,%20transaction%20v%C3%A0%20retry%20432185022afc81d0b8dae2962da0073b.md)

[COM-07 — Keycloak và đồng bộ Identity](08%20%E2%80%94%20Common%20Workflow,%20Scheduler%20&%20Notification/COM-07%20%E2%80%94%20Keycloak%20v%C3%A0%20%C4%91%E1%BB%93ng%20b%E1%BB%99%20Identity%20432185022afc8188bf6bc75fbf89695e.md)
## Bổ sung IAM-RBAC-02 ngày 13/12/2026

**APPROVED — IMPLEMENTATION_PENDING.** D01. System Staff bắt buộc requester khác reviewer và đi qua approval. Adapter SYSTEM là PROPOSED vì workflow hiện thiên business scope. APPLIED chỉ là commit provisioning intent; account ACTIVE cần provider evidence riêng.

[Quyết định D01–D08](../../../../../../06_TASK_MANAGEMENT/TASK_REPORTS/IAM-RBAC-02/01_APPROVED_OWNER_DECISIONS.md)

### IAM-RBAC-04 — Ranh giới D09

Normal System Staff giữ maker–checker. INITIAL_BOOTSTRAP cần Admin và Reviewer độc lập; privileged provisioning và recovery nằm ngoài public workflow và phải có ủy quyền vận hành độc lập. Chưa kích hoạt các chế độ này. [Bootstrap readiness](../../../../../../06_TASK_MANAGEMENT/TASK_REPORTS/IAM-RBAC-04/05_BOOTSTRAP_IMPLEMENTATION_REPORT.md)
