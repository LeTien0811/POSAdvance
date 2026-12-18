-- MB-03: kiểm tra outbox/audit sửa thông tin cơ bản (chỉ đọc).
SELECT membership_id, subject, phone, version, name_synced_at
FROM membership_schema.membership ORDER BY membership_id;
SELECT membership_id, name_change_seq, status, attempt_count,
       new_first_name, new_last_name, last_error, correlation_id, updated_at
FROM membership_schema.member_name_change_outbox
ORDER BY subject, name_change_seq;
SELECT membership_id, actor_membership_id, actor_domain, action,
       before_phone, after_phone, name_change_seq, sync_status, reason, created_at
FROM membership_schema.member_profile_audit ORDER BY created_at DESC LIMIT 50;
