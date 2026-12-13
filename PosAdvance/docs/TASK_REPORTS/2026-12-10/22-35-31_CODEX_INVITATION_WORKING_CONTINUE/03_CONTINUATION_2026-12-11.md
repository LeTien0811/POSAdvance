# Continuation PKG-01–08

- Task ID `2026-12-10_22-35-31_CODEX_INVITATION_WORKING_CONTINUE`, agent CODEX, mode `APPROVED_ARCHITECTURE_REFACTOR`.
- Repository `/home/vance/Documents/PosAdvanceSource/fix/PosAdvance`, branch `main`, baseline HEAD `c5dc669abaccaf885f165c76f18215bdbcaded45`.
- Mốc bắt đầu ghi nhận theo source của continuation vào khoảng 23:49 ngày 2026-12-10. Mốc kết thúc được ghi cuối báo cáo. Múi giờ Asia/Ho_Chi_Minh.
- Tham chiếu ba báo cáo liền trước trong cùng thư mục, [thiết kế duyệt](https://app.notion.com/p/432185022afc80ca8f8fdec7a721bc7b) và [tracker](https://app.notion.com/p/430185022afc80528c15d1243fe575ce). Tracker chỉ được đọc.
- Overall `PARTIAL`. Phạm vi được rà gồm P0–P4. Có 73 file Java và 5 migration source được sửa trong cửa sổ continuation, dựa trên mốc sửa file của working tree. Các capability dưới đây chỉ được đánh giá trên source.

## Luồng đã nối

- `InvitationLifecycleService.acceptStaff/acceptStore` gọi `ApprovalApi.acceptApprovedInvitation`, xác minh người nhận và thực thi `MemberWorkingWriteApiImpl.joinWorking` cùng transaction. `InvitationApprovalVerifier` đối chiếu receipt, token, email, đề xuất đã duyệt, ngày, timezone, Role và binding. Work và lịch sử được ghi trước khi cập nhật invitation và gửi lệnh đồng bộ IAM. Bỏ guard 503 vô điều kiện ở các nhánh này. Các lỗi từ provider thực sự vẫn có thể trả 503.
- `MemberContextApiImpl`, `CurrentActorContext`, `MemberOnboardingService`, `AuthorizationApiImpl` và `ScopedPermissionApiImpl` đọc context và Role từ Work canonical. Store được kiểm tra theo binding Merchant đang hoạt động. Dữ liệu legacy chưa đủ chứng cứ được nhận diện; không dùng để cấp quyền.
- `InvitationDraftService` và `InvitationDraftRecords` lưu draft có version cho Merchant và Store. Approval và writer đối chiếu payload/version; transaction phát hành đánh dấu draft đã gửi. Retry cùng version đã gửi trả invitation đã phát hành.
- `MerchantOperatorRegistrationService` bootstrap Work OWNER rồi bind Store theo ID canonical. Group upgrade đóng projection legacy nếu còn; `GroupProfileService` thêm đọc/sửa và audit profile.
- `WorkingRenewalController` và `WorkingRenewalService` lưu revision và hash nội dung; ký, từ chối, hủy, đưa vào workflow manual, phê duyệt và áp dụng qua scheduler. Điều kiện approver cùng nhánh và cấp cao hơn được áp dụng cả khi đọc hồ sơ và khi replay. Kỳ mới và History dùng chung transaction.
- `WorkingLifecycleScheduler` đánh giá ngày địa phương, chạy áp dụng renewal trước activation/expiration; xử lý từng record và có thể chạy lại. `WorkingProgressScheduler` và `WorkingProgressNotification` đưa thông báo 70% và digest Merchant/Store vào outbox, có khóa chống tạo trùng và đối chiếu phạm vi khi gửi.
- `MemberRoleImpactApiImpl` theo dõi Work, invitation, draft, renewal và liên kết legacy chưa đối soát. Thay Role và retire cùng transaction nếu quyền và phụ thuộc còn lại đều hợp lệ. `MemberRoleWriteApiImpl` nối caller thay Role cũ về canonical; thao tác xóa Role đơn lẻ yêu cầu replacement.
- `V5_40` đến `V5_44` bổ sung provenance, renewal, backfill Store đủ chứng cứ, audit Group và draft invitation. Migration source chưa chạy.

## Đối chiếu 59 Use Case

| Nhóm | Có luồng chính trên source | Còn thiếu hoặc cần kiểm tra |
| --- | --- | --- |
| MEM (14) | 01–03, 06–08, 09–13 | 04–05 và 14 cần rà caller, bulk lock/unlock và các projection lịch sử. MEM-08 mới có join qua Merchant/Store. |
| INV (7) | 01–05 và 07 có đường xử lý Merchant/Store, gồm draft và accept canonical. 06 có pending theo email/expiry. | 01–07 thiếu tích hợp Group; 06 còn rà tìm kiếm và API tương thích. |
| REN (7) | 01–07 có luồng cơ bản, danh sách cá nhân và quản lý trực tiếp. | 02–05 thiếu thông báo yêu cầu ký, trả sửa theo workflow, lý do quyết định đầy đủ và đồng bộ hủy dispatch. 04 chưa có fallback khi không có approver cấp cao hơn. 07 thiếu danh sách theo hàng đợi của người duyệt. |
| MER (6) | 01–05 có luồng Merchant hiện có; wizard và binding Store đã nối canonical. 06 có binding và upgrade. | 04–06 cần đối chiếu trạng thái theo nhánh, tạo Merchant tiếp theo và caller của Group. |
| STO (4) | 01–04 có luồng Store hiện có; create và binding dùng Work canonical. | 03–04 cần rà hành vi hiển thị và thay trạng thái khi binding hoặc Group đổi trạng thái. |
| GRP (4) | 01 có upgrade; 02–03 có profile theo Group hiện tại. | 03 thiếu directory đầy đủ; 04 chưa triển khai cascade/recovery. |
| AUTH (10) | 01–04 và 07–09 có API nền hiện hữu; 05–06 bổ sung impact và retire; 10 chuyển cấp quyền hiện hành sang Work. | 03 và 07 cần rà đầy đủ cross-branch ownership/pool; 05–06 chưa tự xử lý invitation và renewal có chữ ký; 10 cần rà quyền cấu hình, lock ordering, và caller cũ. |
| COM (7) | 01 có branch resolver; 02–03 có scheduler; 04 có thông báo Merchant/Store; 05 có workflow renewal; 06–07 có revalidation, khóa và IAM outbox. | 01 và 04 thiếu coverage Group đầy đủ. 03–07 còn kiểm tra retry sau sự cố, liên thứ tự khóa, caller và tích hợp cũ. |

## Việc tiếp theo và quyết định chưa chốt

1. Group Invitation còn là `PENDING_IMPLEMENTATION`. Nối domain Group, proof workflow, thông báo, lifecycle và join canonical. Làm rõ routing của Group khi workflow hiện yêu cầu Merchant; chưa thêm route phát hành hoặc chấp nhận Group.
2. Hoàn thành tích hợp renewal revision/withdrawal và approval queue, notification Group, bulk member lock và các caller lịch sử. Rà lại policy cấp duyệt cuối cùng khi không có approver cao hơn, Group cấp cao nhất, cascade/recovery khi đổi trạng thái Group, và cách xử lý hồ sơ renewal đã ký khi retire Role.
3. Backfill chỉ chuyển record Store có nguồn phân công, thời hạn và Role xác định duy nhất. Giữ riêng record cần đối soát. Timezone của tổ chức được dùng khi xác minh invitation; migration giữ timezone có bằng chứng trên kỳ legacy. Thông báo digest được chia theo manager, local date và nhánh Merchant/Store. Hai lựa chọn này chưa qua xác minh runtime.
4. Đối chiếu Role/permission seed và quyền profile Group theo môi trường. Kiểm tra các workflow đang chờ đã tạo trước khi bổ sung evidence, các đường IAM và caller UI trước khi rollout.

## Verification

Đã đọc source và đối chiếu import nội bộ trong nhóm file đã sửa, dấu conflict, whitespace và tên migration. `git diff --check -- posadvance-platform` không báo lỗi nhưng Git chưa theo dõi phần lớn cây platform; đã quét trực tiếp file trong cửa sổ thay đổi. Kiểm tra toàn repository có lỗi whitespace trên phần thay đổi bên ngoài platform; chúng được giữ nguyên.

Build, test, application, SQL, migration, provider và runtime đều `NOT_RUN` theo giới hạn Owner. Không đổi dữ liệu thật, commit, push hoặc deploy. Chưa xác minh compiler, Spring wiring, JPQL, Flyway hay concurrency thực tế.

Kết thúc vào 2026-12-11 10:58:28 +0700 theo Asia/Ho_Chi_Minh.
