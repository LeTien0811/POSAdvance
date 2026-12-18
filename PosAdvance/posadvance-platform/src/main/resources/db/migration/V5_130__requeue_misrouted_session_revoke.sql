-- Khóa/đình chỉ member (commit 3/4): xếp hàng lại REVOKE bị worker cũ
-- tiêu thụ nhầm. Trước commit này worker phiên chưa rẽ nhánh event_type
-- nên bản ghi REVOKE (enqueue từ commit 2 khi khóa/đình chỉ) đã bị gọi
-- sang /internal/session-refresh và có thể đã DONE/FAILED mà phiên chưa
-- hề bị thu hồi; bản ghi còn PENDING cũng được cấp lại đủ 3 lượt retry
-- cho endpoint đúng thay vì số lượt đã tốn vào refresh.
--
-- Chỉ động vào bản ghi event_type = 'REVOKE' và chỉ khi member hiện vẫn
-- đang khóa (INACTIVE + ADMIN_LOCK) hoặc đình chỉ chưa hết hạn: đã mở
-- khóa/gỡ đình chỉ/hết hạn thì không đá phiên đăng nhập hợp lệ mới
-- (worker cũng kiểm tra lại điều này trước khi gọi Gateway). Thu hồi
-- phiên idempotent nên xếp hàng lại an toàn; REFRESH không bị đụng.
-- Migration chạy một lần khi Core commit 3 khởi động, cùng lúc worker
-- mới bắt đầu rẽ nhánh đúng; nên triển khai Gateway có
-- /internal/session-revoke trước hoặc cùng đợt để tránh tốn lượt retry.
UPDATE membership_schema.member_session_refresh_outbox AS o
SET status = 'PENDING',
    attempt_count = 0,
    next_attempt_at = NULL,
    claimed_at = NULL,
    claim_token = NULL,
    last_error = NULL,
    updated_at = clock_timestamp()
WHERE o.event_type = 'REVOKE'
  AND o.status IN ('DONE', 'FAILED', 'PENDING')
  AND EXISTS (
      SELECT 1
      FROM membership_schema.membership AS m
      WHERE m.subject = o.subject
        AND ((m.status = 'INACTIVE' AND m.status_origin = 'ADMIN_LOCK')
             OR (m.status = 'SUSPENDED'
                 AND (m.suspended_until IS NULL
                      OR m.suspended_until > clock_timestamp())))
  );
