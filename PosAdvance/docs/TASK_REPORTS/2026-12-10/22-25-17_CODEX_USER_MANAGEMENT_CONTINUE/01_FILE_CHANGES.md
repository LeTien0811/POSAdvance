# File thay đổi

- Sửa `Membership/Service/InvitationLifecycleService.java`: requireNoWork kiểm tra trạng thái hiện hành mới/cũ; requireWorkingInvitationContract chặn accept khi thiếu contract.
- Sửa `Membership/Service/MemberWorkingWriteApiImpl.java`: terminateWorking, expireWorking và markMemberWithoutWork.
- Tạo `Membership/Test/MemberWorkingTerminationTest.java`: test source về kết thúc công việc và giữ lý do khóa; chưa chạy.
- Ba file báo cáo mới trong thư mục checkpoint này. Không thay đổi migration, DTO hay REST contract trong lượt này; accept có thể trả HTTP 503 tạm thời.
