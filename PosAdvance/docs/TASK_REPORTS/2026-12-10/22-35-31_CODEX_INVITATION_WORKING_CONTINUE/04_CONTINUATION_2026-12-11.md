# Continuation PKG-01–08 — Group Invitation và hoàn thiện quản lý người dùng

Task ID `2026-12-10_22-35-31_CODEX_INVITATION_WORKING_CONTINUE`. Agent CODEX. Mode `APPROVED_ARCHITECTURE_REFACTOR`. Repository `/home/vance/Documents/PosAdvanceSource/fix/PosAdvance`, branch `main`, baseline HEAD `c5dc669abaccaf885f165c76f18215bdbcaded45`. Bắt đầu lúc 11:40:01 ngày 11/12/2026 theo Asia/Ho_Chi_Minh. Tiếp nối [03_CONTINUATION_2026-12-11.md](03_CONTINUATION_2026-12-11.md). Overall `PARTIAL`.

## Thay đổi chính

- **Group Invitation.** `GroupInvitationController` cung cấp draft, chỉnh draft, search/detail, send/resend, inspect, accept, decline và revoke. `GroupInvitationService` dùng receipt scope Group thật và token có generation, tái kiểm tra Role/Owner Pool, timezone, kỳ hạn và revision. `InvitationApprovalVerifier.requireAcceptance` cùng `MemberWorkingWriteApi.joinWorking` ghi Work/History trong transaction accept. Pending theo email đã xác minh được hợp nhất vào session hiện có. Scheduler kết thúc invitation hết hạn. UI nhận link Group dùng trang accept hiện có, có vùng lưu token riêng. API send/resend yêu cầu `Idempotency-Key` theo contract Approval hiện hành.
- **Workflow và Notification.** `WorkflowSubmission.withinScope`, `WorkflowLifecycle`, `WorkflowApprovedExecutor` và `AuthorizationFenceApi.withinGroup` giữ Group ID tách khỏi Merchant ID. Inbox hỗ trợ lọc loại yêu cầu như `WORKING_RENEWAL`; reviewer vẫn được kiểm tra theo scope và quyền. Outbox Group pin mẫu hệ thống và kiểm tra lại Group/recipient/source trước gửi. Tính ngày 70% theo timezone của kỳ làm việc; digest phân theo manager, nhánh và ngày. Catch-up chạy cho kỳ còn hiệu lực. Trạng thái gửi chưa rõ giữ quy trình đối soát.
- **Membership.** `MemberWorkingController` thêm detail, directory theo scope/branch, tìm theo tên/email/ID và history theo phạm vi quản lý. `MemberQueryApiImpl` chiếu canonical Work và snapshot History vào API cá nhân cũ, giữ bản ghi legacy chỉ để đọc quá khứ. `bulkSetMemberSuspended` dùng transaction chung và khóa theo thứ tự. Mở khóa yêu cầu lý do trạng thái `MANAGER_SUSPENSION`, Work còn hiệu lực và Role hợp lệ.
- **Organization.** `GroupProfileController` cung cấp directory, profile và danh sách Merchant hiệu lực theo Group. `MerchantGroupAssignmentApi.createChildMerchant` tạo Merchant và binding cùng transaction, sau kiểm tra quyền và Group active. Giữ yêu cầu consent riêng với Merchant có sẵn. Group ở trạng thái không hiệu lực tiếp tục chặn quyền qua resolver nhánh. Không sửa trạng thái hàng loạt của các đối tượng con.
- **Renewal.** `WorkingRenewalNotification` dùng outbox cho yêu cầu ký. Công cụ xử lý approval lưu lý do và nhận `return-for-correction`. Hồ sơ đã ký được giữ nguyên nội dung/chữ ký, draft kế tiếp tham chiếu hồ sơ cũ và cần ký lại. Khi hủy hồ sơ nguồn, scheduler đồng bộ cancel với Workflow trong transaction khác để tránh đảo thứ tự khóa. Replay vẫn đối chiếu signer revision, trạng thái, requester/reviewer và branch trước khi áp dụng.
- **Role Maintenance.** Theo dõi Group Invitation draft/pending trong `MemberRoleImpactApiImpl`. Batch replacement khóa nhánh và thành viên theo thứ tự trước khi đổi các phân công. Retirement kiểm tra phụ thuộc lại trong transaction, giữ nguyên invitation và renewal đã ký cho đến khi lifecycle hợp lệ xử lý chúng.

## Đối chiếu 59 Use Case

| Nhóm | Phạm vi so với checkpoint trước |
| --- | --- |
| MEM-01–14 | Bổ sung 04–05 và 14 ở tầng source. 01–03 và 06–13 giữ luồng canonical hiện có. Cần review các caller cũ, đặc biệt màn quản lý và hiển thị history legacy. |
| INV-01–07 | Nối Group draft/edit, send/resend, inspect, accept, decline/revoke, search/pending và expiration. Đã nối UI nhận lời mời Group. Chưa có màn quản trị Group Invitation đầy đủ trên UI. |
| REN-01–07 | Bổ sung yêu cầu ký, trả sửa, lý do quyết định, đồng bộ hủy và lọc queue. Duyệt khi không có cấp trên đủ quyền vẫn bị chặn. Group có scheduler áp dụng khi hồ sơ đã được phê duyệt hợp lệ. Cần đối chiếu hành vi hủy sau khi đã phê duyệt và trước khi áp dụng nếu muốn mở thêm chuyển trạng thái. |
| MER-01–06 | Bổ sung tạo và liệt kê Merchant trực thuộc Group. Giữ validation binding đang hiệu lực. Chưa bổ sung luồng consent độc lập để liên kết Merchant hiện hữu. |
| STO-01–04 | Giữ create/update/query/status hiện có. Quyền theo Store vẫn phụ thuộc Merchant/Group binding hiệu lực; chưa xác minh hành vi giao diện khi branch bị vô hiệu hóa. |
| GRP-01–04 | 01–03 có source nâng cấp, profile/detail và directory trong phạm vi actor. 04 chưa có endpoint đổi trạng thái Group. Cần chốt actor có quyền khôi phục khi Group đã inactive và policy cascade/recovery của đối tượng con. |
| AUTH-01–10 | 05–06 và 10 bổ sung tracking Group Invitation, replacement theo lô và fence Group. Giữ APIs 01–04 và 07–09 hiện có; cần review cấu hình quyền, Role Pool, mẫu System và Actor cross-branch. |
| COM-01–07 | Group đã vào workflow/outbox, kiểm tra branch, mốc 70%, digest và thông báo ký. Activation/expiration hiện có đi qua Group branch. Cần review tích hợp provider, lock ordering xuyên module, notification/error retry và IAM thực tế. |

## Migration source và xác minh

- `V5_45` bổ sung phạm vi Group cho Notification Delivery. `V5_46` bổ sung scope và lý do/correction cho Approval và liên kết revision renewal. `V5_47` thêm dữ liệu Group Invitation, bao gồm unique invitation PENDING theo Group/email.
- Có 59 file Java và 3 migration source trong cửa sổ thay đổi backend. Bổ sung 4 file caller UI trong workspace MerchantPosAdvanceUi. Git backend chưa theo dõi phần lớn cây platform. Git UI trả lỗi `bad tree object HEAD` khi lấy status, nên phần UI được rà trực tiếp trên file.
- Rà tĩnh import nội bộ, ghép dấu, whitespace, xung đột, migration version và các caller đã nối. Thêm test source cho tenant scope và revision; chưa chạy.
- Build, test, application, SQL, migration, provider và runtime đều `NOT_RUN`. Không sửa dữ liệu ứng dụng, commit, push hoặc deploy. Không xác nhận Flyway, JPA, Angular, lock ordering hay hành vi concurrency qua runtime.
- [Theo Dõi Công Việc](https://app.notion.com/430185022afc80528c15d1243fe575ce) đã được nối thêm một mục continuation, giữ lịch sử.

Ưu tiên tiếp theo là chốt đường khôi phục trạng thái Group và chính sách phê duyệt gia hạn khi không có cấp trên. Tiếp tục rà các caller quản trị, đối soát record legacy chưa đủ bằng chứng và thực hiện xác minh trong môi trường Owner phê duyệt.

Kết thúc lúc 2026-12-11 11:53:09 +0700 theo Asia/Ho_Chi_Minh.
