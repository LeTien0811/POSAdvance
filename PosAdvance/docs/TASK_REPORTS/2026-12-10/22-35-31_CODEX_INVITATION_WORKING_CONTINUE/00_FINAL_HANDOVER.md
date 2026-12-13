# Checkpoint source — Invitation và Working

- Task ID: 2026-12-10_22-35-31_CODEX_INVITATION_WORKING_CONTINUE; Agent: CODEX; bắt đầu 2026-12-10 22:35:31; checkpoint 2026-12-10 22:40:43 +0700; timezone Asia/Ho_Chi_Minh.
- Repository: /home/vance/Documents/PosAdvanceSource/fix/PosAdvance; branch main; baseline HEAD c5dc669abaccaf885f165c76f18215bdbcaded45.
- Phạm vi: tiếp tục P0–P4 theo Owner; tham chiếu 22-25-17_CODEX_USER_MANAGEMENT_CONTINUE.
- Overall: PARTIAL; REVIEW_REQUIRED; TEST_NOT_RUN. Chưa hoàn thành P0, chưa bắt đầu P1–P4.
- Có source lưu/đọc kỳ hạn lời mời, xác minh kỳ hạn trong proposal phê duyệt và timezone tổ chức; giữ nguyên hạn chế account trừ WORK_ENDED. Test source chưa chạy.
- Invitation accept vẫn bị chặn 503: chưa nối joinWorking; writer/context/authorization còn phụ thuộc legacy và chưa thể bảo đảm một nguồn sự thật. Không tuyên bố đã bỏ guard.
- Thiếu: cấp phát phân công atomic, cutover legacy và onboarding/workflow, invitation GROUP/draft/edit; Organization, Renewal, Scheduler, Notification và Role Maintenance theo yêu cầu. Nên tiếp tục bằng hợp đồng execution của ApprovalApi.requireInvitationExecution, khóa identity/organization/member, xác minh role và term, sau đó cutover caller cùng transaction.
- Không có quyết định Owner mới. Build/Test/Runtime/SQL/Migration/DB: NOT RUN. Không commit/push.
