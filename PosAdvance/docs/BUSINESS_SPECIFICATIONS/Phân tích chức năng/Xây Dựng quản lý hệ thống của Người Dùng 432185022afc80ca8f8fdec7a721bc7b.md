# Xây Dựng quản lý hệ thống của Người Dùng

## Bổ sung quyết định nền tảng — 12/12/2026

Các quyết định TL-00–02 đã tích hợp vào bảng quyết định, Modular và Use Case gốc. Trang 00 chỉ lưu truy vết. Bảng 59 UC bên dưới là checkpoint lịch sử ngày 11/12. Danh mục hiện có 62 trang UC (60 hiện hành, 2 lưu lịch sử MEM-07/AUTH-07); ba UC mới GRP-05, GRP-06, AUTH-11 chưa kiểm chứng source. Giữ các quyết định khác ngoài phạm vi thay đổi.

## Quyết định Owner bổ sung — 11/12/2026, 15:29 (UTC+7)

APPROVED: DEC-01/02 — Group Owner tự đình chỉ: Group Owner hoặc System Manager đủ quyền có thể khôi phục. System Manager đình chỉ: chỉ System Manager có thẩm quyền được khôi phục; Group Owner tuyệt đối không được gỡ đình chỉ hệ thống. Toàn bộ cây và Member thuộc nhánh ngừng hoạt động/truy cập. Lưu nguồn đình chỉ và audit; recovery không tự mở khóa hạn chế độc lập. Đường recovery chuyên biệt vẫn cần triển khai.

APPROVED: DEC-03 — xác nhận ngoại lệ người lập là quản lý cao nhất thực hiện duyệt riêng sau khi Member ký; giữ kiểm tra quyền, nhánh, revision và chữ ký.

DEC-04 — APPROVED về hủy APPROVED trước APPLIED ngay khi transaction thành công; Owner thay yêu cầu gửi email báo lý do bằng ưu tiên thu hồi SMTP. Giới hạn kỹ thuật: SMTP chuẩn không bảo đảm thu hồi thư đã được máy chủ tiếp nhận (RFC 5321, [https://www.rfc-editor.org/rfc/rfc5321.html](https://www.rfc-editor.org/rfc/rfc5321.html)). Cần review Notification/Outbox/provider hiện có: hủy lệnh chưa gửi, vô hiệu hóa link/token nếu có, đối soát trạng thái chưa rõ, chỉ gọi recall nếu provider thực sự hỗ trợ. Không mặc định gửi thêm email hủy. Phương án thông báo khi email đã gửi và không thể recall: NEEDS_DECISION. Không phụ thuộc kết quả recall để chuyển CANCELLED; giữ audit/lý do và chống race CANCEL/APPLY.

DEC-05 (lịch sử 11/12): luồng nâng cấp khi tạo Merchant thứ hai đã bị TL-01/02 thay thế. Hiện hành: Group được tạo ngay từ setup; Merchant/Store tạo trực tiếp trong nhánh; giữ giới hạn không mời/liên kết tổ chức ngoài V1.

Bản bổ sung này ưu tiên hơn các ghi chú trước về quyền gỡ đình chỉ và gửi email hủy. Trạng thái source/verification không thay đổi.

## Bảng tổng hợp 59 Use Case — checkpoint lịch sử 11/12/2026 (không dùng làm trạng thái hiện hành)

**Đã cập nhật 59/59 trang Use Case và 8/8 trang module. Overall: PARTIAL / REVIEW_REQUIRED; VERIFY: NOT_RUN.**

| Module | Tổng UC | 🟢 Source reported | 🟡 Partial/review | 🟠 Change required |
| --- | --- | --- | --- | --- |
| [01 — Membership | Member & WorkingContext](X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/01%20%E2%80%94%20Membership%20Member%20&%20WorkingContext%20432185022afc815c8d42e025a2536475.md) | 14 | 5 | 7 | 2 |
| [02 — Invitation](X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/02%20%E2%80%94%20Invitation%20432185022afc815ab1abe87281835bd7.md) | 7 | 3 | 4 | 0 |
| [03 — Working Renewal](X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/03%20%E2%80%94%20Working%20Renewal%20432185022afc810aa35cd8f563271794.md) | 7 | 3 | 0 | 4 |
| [04 — Merchant](X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/04%20%E2%80%94%20Merchant%20432185022afc81809efaf5b291580bbc.md) | 6 | 1 | 2 | 3 |
| [05 — Store](X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/05%20%E2%80%94%20Store%20432185022afc81ea97b6c809b64f9bf4.md) | 4 | 1 | 2 | 1 |
| [06 — Group](X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/06%20%E2%80%94%20Group%20432185022afc81d9b14af52d0214843e.md) | 4 | 2 | 0 | 2 |
| [07 — Authorization | Role & Permission](X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/07%20%E2%80%94%20Authorization%20Role%20&%20Permission%20432185022afc81509f74c107329e6fdf.md) | 10 | 1 | 7 | 2 |
| [08 — Common | Workflow, Scheduler & Notification](X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/08%20%E2%80%94%20Common%20Workflow,%20Scheduler%20&%20Notification%20432185022afc81548bcbed6ef55c4e86.md) | 7 | 0 | 1 | 6 |
| **Tổng** | **59** | **16** | **23** | **20** |

Phân loại theo mức độ bằng chứng và tác động của DEC-01–05 mới, không phải tỷ lệ source hoàn thành hay test pass. Mỗi UC chỉ tính một nhóm chính; CHANGE_REQUIRED có thể đã có source cũ. GRP-04 chưa có endpoint đổi trạng thái Group, là PENDING_IMPLEMENTATION đối với capability đó và được xếp CHANGE_REQUIRED trong bảng để không đếm hai lần. 0/59 UC có bằng chứng compile/test/runtime verified trong các báo cáo này.

Ưu tiên tiếp theo: Group status/recovery và ngừng hoạt động toàn nhánh (DEC-01/02); ngoại lệ duyệt renewal cấp cao nhất và hủy trước APPLIED có email lý do (DEC-03/04); thu gọn luồng liên kết tổ chức V1 (DEC-05); review caller, Role Pool, migration V5_32–V5_47, lock ordering và UI quản trị. Không chạy build/test/migration hoặc sửa source trong lượt cập nhật Notion này.

Các phần thiết kế ngày 10/12 bên dưới được giữ làm baseline lịch sử; quyết định Owner mới ở phần tiếp theo và ghi chú từng UC ưu tiên nếu mâu thuẫn.

## Cập nhật quyết định Owner và tiến độ source — 11/12/2026

**Quyết định nghiệp vụ mới (APPROVED)** — ưu tiên hơn nội dung baseline ngày 10/12 khi mâu thuẫn. Không đồng nghĩa đã triển khai.

| Mã | Quyết định Owner |
| --- | --- |
| DEC-01 | Group Owner và System Manager có quyền vô hiệu hóa/khôi phục Group. System Manager có thể quan sát hoạt động bán hàng Group và đình chỉ khi hoạt động không chính xác hoặc có gian lận. |
| DEC-02 | Group INACTIVE: toàn bộ cây Merchant/Store trực thuộc ngừng hoạt động; Member thuộc nhánh Group bị tạm đình chỉ truy cập hệ thống. |
| DEC-03 | Khi người lập renewal chính là cấp quản lý cao nhất và không còn cấp cao hơn, người lập thực hiện duyệt tại chức năng duyệt riêng; không tự động duyệt ngay khi lập. Vẫn phải có chữ ký Member và kiểm tra revision/quyền hợp lệ. |
| DEC-04 | Cho phép hủy Renewal APPROVED nhưng chưa APPLIED; hủy ngay, gửi email thông báo đơn bị hủy kèm lý do. Không coi email phê duyệt đã gửi là bằng chứng runtime nếu chưa kiểm chứng. |
| DEC-05 (đã cập nhật theo TL-01/02) | V1 tạo Group từ Setup Wizard, mọi Merchant mới trực thuộc Group; Store tạo trong Merchant. Không upgrade bắt buộc hoặc mời/liên kết tổ chức ngoài V1. Invitation nhân viên theo GROUP/MERCHANT/STORE vẫn thuộc scope. |

**Các chi tiết kỹ thuật cần review, không tự biến thành quyết định Owner:** cơ chế khôi phục Group khi actor bị đình chỉ (đường quản trị chuyên biệt); phân biệt đình chỉ do System Manager và tự đình chỉ của Owner, quyền gỡ đình chỉ hệ thống cần làm rõ để tránh vô hiệu hóa kiểm soát gian lận; khôi phục chỉ quyền đủ điều kiện, không mở khóa hạn chế độc lập; lưu lý do, audit, fence giao dịch và xử lý phiên đang hoạt động. DEC-03 không cho phép Member tự ký thay hoặc bypass chữ ký; giới hạn ngoại lệ ở người lập là quản lý cao nhất. DEC-04 cần khóa cạnh tranh CANCEL/APPLY, nguồn trạng thái canonical và outbox email có retry/dedup; quyền hủy cụ thể theo scope/permission cần đối chiếu policy. Không tự đảo kỳ đã APPLIED.

## Quy ước đánh dấu triển khai

- 🟢 SOURCE_REPORTED — báo cáo có luồng source chính theo thiết kế hiện tại; chưa xác minh mã nguồn trực tiếp, chưa nghiệm thu.
- 🟡 PARTIAL / REVIEW_REQUIRED — có source nhưng còn thiếu phạm vi, caller, hoặc bằng chứng cụ thể.
- 🟠 CHANGE_REQUIRED — thiết kế đã được Owner điều chỉnh; chưa có bằng chứng triển khai quyết định mới (có thể đã có source cũ).
- 🔴 PENDING_IMPLEMENTATION — báo cáo xác nhận chưa triển khai capability chính.
- VERIFY: NOT_RUN — compile/build, test, runtime, SQL/migration và external provider đều chưa chạy. Không dùng dấu xanh như TEST_VERIFIED.

Nguồn tiến độ: báo cáo Codex 03_CONTINUATION_[2026-12-11.md](http://2026-12-11.md) (10:58:28) và 04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md) (11:53:09, UTC+7), cùng nhật ký dừng do usage limit. Repository fix/PosAdvance; baseline HEAD c5dc669abaccaf885f165c76f18215bdbcaded45. Overall PARTIAL / REVIEW_REQUIRED. Migration V5_32–V5_47 chưa thực thi. [Theo Dõi Công Việc](https://app.notion.com/p/Theo-D-i-C-ng-Vi-c-430185022afc80528c15d1243fe575ce?pvs=21).

Đính chính quyết định trước đã chốt: tối đa một slot PENDING hoặc WORKING; Store Manager là STAFF; delegation được cấp Permission đúng scope/policy dù actor không sở hữu Permission đó, không được nâng quyền gián tiếp; Luồng Group upgrade cũ chỉ lưu truy vết; onboarding mới tạo Owner cấp Group và Role Pool từ đầu. Các chi tiết chưa xác minh không được coi là hoàn thành.

## Tổng quan thiết kế đích — 10/12/2026

Tài liệu tổng hợp các quyết định thảo luận từ trưa đến chiều. Đây là baseline nghiệp vụ, không phải xác nhận triển khai. Các DTO, endpoint, error code, schema và test là đề xuất kỹ thuật để review.

## Quyết định đã thống nhất

| Chủ đề | Quyết định |
| --- | --- |
| Danh tính | Member là người; Keycloak xác thực subject và email verified |
| Công việc | MemberWorkingContext thay ba MemberAssignment, MemberRoleAssignment và WorkTerm; roleId trực tiếp; nhiều kỳ lịch sử, tối đa một WORKING |
| Scope | GROUP/MERCHANT/STORE; MemberType OWNER/STAFF; Store không OWNER |
| Vòng đời | PENDING/WORKING/INACTIVE; giữ kỳ cũ INACTIVE; history snapshot trước/sau |
| Gia hạn | Quản lý trực tiếp lập, Member ký, cấp cao cùng nhánh duyệt; kỳ mới riêng; duyệt trễ chỉ khi chưa có việc mới |
| Role | Initial Role SYSTEM; Role Pool thuộc Group từ onboarding mới; dùng chung theo scope; tùy chỉnh luôn sao chép; bỏ RoleMerchantAssignment |
| Đổi Role | Thay đổi quản trị quyền/Role/phạm vi khi tất cả Member chịu tác động INACTIVE; chặn request mới, đồng bộ transaction, ghi history, mở lại có điều kiện; khóa khẩn cấp không trì hoãn |
| Ngừng Role | Chọn Role thay thế; xử lý mọi công việc phụ thuộc và lời mời/đơn gia hạn; chỉ cấp quản lý đủ phạm vi được vô hiệu hóa |
| Tổ chức | Group tạo từ Setup Wizard trước Merchant đầu; Owner cấp Group từ đầu; Merchant thuộc Group, Store thuộc Merchant; không upgrade bắt buộc. Group duy nhất sở hữu tập Capability. |
| Cách ly | Permission + scope + nhánh tổ chức; Capability Group + readiness là điều kiện nghiệp vụ bổ sung; Merchant B không quản lý Store A1; Role chung không chia sẻ dữ liệu. Backend trả View/Action, không danh sách Permission nội bộ cho UI vận hành. |
| Scheduler | 00:00 theo timezone; kích hoạt, hết hạn, gia hạn; thông báo 70% riêng Member và bảng tổng hợp cho quản lý, không spam |

## Kiến trúc module

Membership sở hữu Member, Context, History, Invitation, Renewal (hai trang chuyên đề riêng). Merchant sở hữu Merchant và hai assignment tổ chức; Store và Group riêng; Authorization sở hữu Role, Permission, RolePermissionAssignment. Tổng 13 Entity logic cốt lõi, không tính infrastructure. Common điều phối Workflow/Notification/Scheduler, không tạo thêm bảng chỉ vì chia trang.

## Quy tắc chung

- getMe xác minh Keycloak live và verified email, tra Member, công việc, lời mời và lịch sử; không tự tạo Member ngoài luồng hợp lệ.
- Không tin actor scope/ID do client gửi; kiểm tra quan hệ ACTIVE thực tế trước pagination và mutation.
- Không tự nâng quyền khi đổi ownership Role. Không cấp quyền hồi tố. Không tự mở khóa Member vốn bị hạn chế.
- Member tự xem toàn bộ lịch sử của mình; quản lý chỉ xem lịch sử thuộc phạm vi có thẩm quyền, cần snapshot nhánh lịch sử.

## Chưa chốt / cần review

Một slot PENDING/WORKING; chặn lời mời ngay lúc gửi hay lúc accept (người dùng thiên về phải nghỉ trước khi nhận); cấp duyệt khi không còn quản lý cao hơn; mapping scope Role/Permission cụ thể và quyền cấp Permission; lý do khóa và batch maintenance; chính sách role retirement với đơn đã ký; FK và provenance native Store; migration, index, idempotency, retry, timezone, contract Workflow hiện có. Không coi các giải pháp kỹ thuật này là đã triển khai.

## Tham chiếu lịch sử

[Thiết kế lại nền tảng Member – Merchant – Store – Group – Invitation – Authorization (10/12/2026)](https://app.notion.com/p/Thi-t-k-l-i-n-n-t-ng-Member-Merchant-Store-Group-Invitation-Authorization-10-12-2026-432185022afc81e785c3f0568389a873?pvs=21) — giữ làm lịch sử, các quyết định mới ở đây ưu tiên khi mâu thuẫn. Không thay đổi các tài liệu cũ hoặc source.

## Điều hướng

Các trang module bên dưới chứa Entity, lỗi, phụ thuộc và các trang Use Case chi tiết. Mỗi UC theo 9 mục thống nhất; route và mã lỗi cần review trước triển khai.

[01 — Membership | Member & WorkingContext](X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/01%20%E2%80%94%20Membership%20Member%20&%20WorkingContext%20432185022afc815c8d42e025a2536475.md)

[02 — Invitation](X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/02%20%E2%80%94%20Invitation%20432185022afc815ab1abe87281835bd7.md)

[03 — Working Renewal](X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/03%20%E2%80%94%20Working%20Renewal%20432185022afc810aa35cd8f563271794.md)

[04 — Merchant](X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/04%20%E2%80%94%20Merchant%20432185022afc81809efaf5b291580bbc.md)

[05 — Store](X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/05%20%E2%80%94%20Store%20432185022afc81ea97b6c809b64f9bf4.md)

[06 — Group](X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/06%20%E2%80%94%20Group%20432185022afc81d9b14af52d0214843e.md)

[07 — Authorization | Role & Permission](X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/07%20%E2%80%94%20Authorization%20Role%20&%20Permission%20432185022afc81509f74c107329e6fdf.md)

[08 — Common | Workflow, Scheduler & Notification](X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/08%20%E2%80%94%20Common%20Workflow,%20Scheduler%20&%20Notification%20432185022afc81548bcbed6ef55c4e86.md)