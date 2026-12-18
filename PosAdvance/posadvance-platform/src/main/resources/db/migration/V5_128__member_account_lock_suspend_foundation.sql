-- Khóa/đình chỉ member (commit 1/4): nền tảng BE Core, additive only.
-- Khóa = status INACTIVE + status_origin ADMIN_LOCK; INACTIVE vòng đời
-- thường mang status_origin LIFECYCLE (dữ liệu cũ mặc định LIFECYCLE).
-- Đình chỉ = status SUSPENDED + suspended_until bắt buộc có mốc hết hạn
-- (ràng buộc mốc bắt buộc do tầng nghiệp vụ commit 2 ép; DB chỉ cấm
-- suspended_until nằm ngoài trạng thái SUSPENDED để không chặn dữ liệu cũ).

ALTER TABLE membership_schema.membership
    ADD COLUMN suspended_until timestamptz,
    ADD COLUMN status_origin text;

UPDATE membership_schema.membership
SET status_origin = 'LIFECYCLE'
WHERE status = 'INACTIVE' AND status_origin IS NULL;

ALTER TABLE membership_schema.membership
    ADD CONSTRAINT ck_membership_status_origin
        CHECK (status_origin IS NULL OR status_origin IN ('ADMIN_LOCK', 'LIFECYCLE')),
    ADD CONSTRAINT ck_membership_admin_lock_inactive
        CHECK (status_origin IS DISTINCT FROM 'ADMIN_LOCK' OR status = 'INACTIVE'),
    ADD CONSTRAINT ck_membership_suspended_until_status
        CHECK (suspended_until IS NULL OR status = 'SUSPENDED');

-- Worker hết hạn đình chỉ (commit 2) + lazy expiry quét theo mốc này.
CREATE INDEX idx_membership_suspended_until
    ON membership_schema.membership (suspended_until)
    WHERE status = 'SUSPENDED';

-- Audit trạng thái dùng chung bảng member_profile_audit (MB-01).
ALTER TABLE membership_schema.member_profile_audit
    DROP CONSTRAINT ck_member_profile_audit_action,
    ADD CONSTRAINT ck_member_profile_audit_action
        CHECK (action IN ('PROFILE_UPDATE', 'NAME_SYNC', 'NAME_SYNC_FAILED',
                          'ACCOUNT_LOCK', 'ACCOUNT_UNLOCK', 'ACCOUNT_SUSPEND',
                          'ACCOUNT_UNSUSPEND', 'ACCOUNT_SUSPEND_EXPIRED'));

-- Outbox phiên MB-05 dùng chung cho làm mới JWT và thu hồi phiên khi
-- khóa/đình chỉ (commit 3); bản ghi cũ mặc định REFRESH.
ALTER TABLE membership_schema.member_session_refresh_outbox
    ADD COLUMN event_type text NOT NULL DEFAULT 'REFRESH',
    ADD CONSTRAINT ck_session_refresh_event_type
        CHECK (event_type IN ('REFRESH', 'REVOKE'));

-- Mail trạng thái tài khoản dùng chung hàng đợi MB-05, dedupe theo
-- (correlation_id, field_kind) như mail tên/SĐT.
ALTER TABLE membership_schema.member_profile_mail_queue
    DROP CONSTRAINT ck_profile_mail_field,
    ADD CONSTRAINT ck_profile_mail_field
        CHECK (field_kind IN ('PHONE', 'NAME', 'ACCOUNT_STATUS'));
