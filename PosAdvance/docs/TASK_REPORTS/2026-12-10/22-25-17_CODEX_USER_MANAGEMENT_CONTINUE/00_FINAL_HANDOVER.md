# Checkpoint — User Management Foundation

- Task ID: 2026-12-10_22-25-17_CODEX_USER_MANAGEMENT_CONTINUE; Agent: CODEX; phạm vi PKG-01–08.
- Bắt đầu: 2026-12-10 22:25:17; checkpoint: 2026-12-10 22:27:48 +0700; timezone Asia/Ho_Chi_Minh.
- Repository: /home/vance/Documents/PosAdvanceSource/fix/PosAdvance; branch main; baseline HEAD c5dc669abaccaf885f165c76f18215bdbcaded45.
- Tham chiếu: 2026-12-10/21-30-19_CODEX_CONTINUE_CORE.
- Overall: PARTIAL; source mới REVIEW_REQUIRED; TEST_NOT_RUN. Không đủ cơ sở tuyên bố các package hoàn thành.
- Invitation: kiểm tra slot PENDING/WORKING trong cả working context và assignment cũ. Chặn accept mới khi invitation chưa chứa kỳ hạn/múi giờ được phê duyệt, tránh ghi ACCEPTED chỉ bằng dữ liệu cũ. Đây là chặn tạm, chưa phải triển khai accept.
- Member Working: termination/expiration chuyển Member đang ACTIVE sang INACTIVE, lý do WORK_ENDED; Member đã bị hạn chế giữ nguyên lý do. Đã thêm test source; chưa chạy.
- Còn thiếu: contract mời có kỳ hạn, timezone và bằng chứng approval; accept atomic và cutover legacy; phần lớn lifecycle invitation, renewal/workflow, scheduler/notification, role retirement, group và migration/backfill. Không đủ căn cứ coi các use case còn lại hoàn tất.
- Blocker kỹ thuật: hệ thống invitation hiện chưa mang dữ liệu kỳ hạn đã phê duyệt; vẫn cần triển khai trong phạm vi. Không yêu cầu quyết định Owner mới để tiếp tục công việc độc lập.
- Next: nối invitation/working theo dữ liệu và approval được khóa trong transaction, rồi hoàn thiện renewal, workflow và scheduler; kiểm tra locking và schema trước test.
- Build/Test/Runtime/SQL/Migration/DB: NOT RUN; email không gửi; không commit/push.
