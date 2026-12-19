-- Đặt lại mật khẩu member qua Keycloak execute-actions (commit 1/3):
-- nền tảng BE Core, additive only. Keycloak tự sinh link + gửi mail
-- UPDATE_PASSWORD; Core không bao giờ nhìn thấy mật khẩu/link/token.
-- Commit này chưa có controller/engine/UI.

-- 1) Audit reset dùng chung bảng member_profile_audit (MB-01), giữ nguyên
-- toàn bộ action cũ (PROFILE_UPDATE/NAME_SYNC/NAME_SYNC_FAILED của V5_123
-- + ACCOUNT_* của V5_128) và thêm 2 action reset:
-- PASSWORD_RESET_REQUESTED = Keycloak đã nhận yêu cầu gửi mail (2xx),
-- PASSWORD_RESET_FAILED    = lần bấm thất bại chắc chắn chưa gửi được
-- (lỗi mơ hồ/timeout sau execute-actions do tầng engine quyết định ghi).
ALTER TABLE membership_schema.member_profile_audit
    DROP CONSTRAINT ck_member_profile_audit_action,
    ADD CONSTRAINT ck_member_profile_audit_action
        CHECK (action IN ('PROFILE_UPDATE', 'NAME_SYNC', 'NAME_SYNC_FAILED',
                          'ACCOUNT_LOCK', 'ACCOUNT_UNLOCK', 'ACCOUNT_SUSPEND',
                          'ACCOUNT_UNSUSPEND', 'ACCOUNT_SUSPEND_EXPIRED',
                          'PASSWORD_RESET_REQUESTED', 'PASSWORD_RESET_FAILED'));

-- Cooldown chống spam mail: tra lần PASSWORD_RESET_REQUESTED gần nhất
-- của một member (membership_id + action + created_at DESC).
CREATE INDEX idx_member_profile_audit_cooldown
    ON membership_schema.member_profile_audit (membership_id, action, created_at DESC);

-- Truy vết theo actor: ai đã tác động lên member nào, gần nhất trước.
CREATE INDEX idx_member_profile_audit_actor_created
    ON membership_schema.member_profile_audit (actor_membership_id, created_at DESC);

-- 2) Trạng thái claim/cooldown reset theo member (engine commit 2 dùng
-- để chống hai admin bấm cùng lúc chỉ một mail được gửi).
-- membership_id cùng kiểu text với membership.membership_id /
-- member_profile_audit.membership_id, không FK như các bảng audit/outbox
-- hiện có của module membership.
-- claimed_until     = mốc hết hạn claim đang giữ (NULL = không ai giữ).
-- last_requested_at = mốc lần gửi mail reset thành công gần nhất
--                     (NULL = chưa từng), nguồn tính cooldown.
CREATE TABLE membership_schema.member_password_reset_state (
    membership_id text PRIMARY KEY,
    claimed_until timestamptz,
    last_requested_at timestamptz
);
