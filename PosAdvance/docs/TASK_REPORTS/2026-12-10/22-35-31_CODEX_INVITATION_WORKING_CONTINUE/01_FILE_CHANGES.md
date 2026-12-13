# Thay đổi

- Request DTO CreateStaffInvitationRequest, CreateStoreInvitationRequest: workingStart, workingEnd, timeZoneId; các client cũ thiếu field sẽ bị từ chối.
- Entity StaffInvitation, StoreInvitation: ánh xạ 3 cột kỳ hạn chung; InvitationIssueService lưu và response trả kỳ hạn qua StaffInvitationResponse/InvitationReadService.
- InvitationApprovalCommands.checkWorkingTerm: xác minh ngày, timezone nơi làm việc; InvitationApprovalVerifier.verify: đối chiếu proposal và kiểm tra timezone/hiệu lực lúc xác minh.
- InvitationLifecycleService.resolveRecipient: chỉ mở lại INACTIVE có lý do WORK_ENDED; trường hợp khác từ chối.
- MemberContextApiImpl: giữ đối chiếu Role cũ và working mới; chưa cutover.
- V5_39__invitation_working_term.sql: thêm cột nullable và kiểm tra ngày; không backfill dữ liệu chưa có bằng chứng; SQL NOT EXECUTED.
- InvitationWorkingTermTest: test source ngày và timezone; chưa chạy. Trước deploy phải cập nhật UI theo request mới và review migration với schema thực tế.
