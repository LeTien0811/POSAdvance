-- MB-02: kiểm tra vận hành poller đồng bộ tên (chỉ đọc).
-- 1) Đếm outbox theo trạng thái.
SELECT status, count(*) FROM membership_schema.member_name_change_outbox GROUP BY status;

-- 2) Bản PENDING chờ lâu nhất.
SELECT outbox_id, subject, name_change_seq, attempt_count, next_attempt_at, last_error, created_at
FROM membership_schema.member_name_change_outbox
WHERE status = 'PENDING'
ORDER BY created_at
LIMIT 10;

-- 3) Bản FAILED mới nhất.
SELECT outbox_id, subject, name_change_seq, attempt_count, last_error, updated_at
FROM membership_schema.member_name_change_outbox
WHERE status = 'FAILED'
ORDER BY updated_at DESC
LIMIT 10;
