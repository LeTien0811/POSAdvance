-- MB-01: nền tảng sửa thông tin cơ bản member (tên + SĐT).
-- Trước khi chạy trên DB có dữ liệu thật phải chạy scripts/member-phone-audit.sql;
-- nếu còn SĐT trùng thật sau chuẩn hóa, tạo unique index sẽ lỗi và migration dừng (fail-safe).

-- 1) Chuẩn hóa SĐT cũ: bỏ [\s.\-()] -> +840/+84 thành 0 -> rỗng thành NULL.
UPDATE membership_schema.membership AS m
SET phone = n.normalized
FROM (
    SELECT membership_id,
           CASE
               WHEN stripped = '' THEN NULL
               WHEN stripped LIKE '+840%' THEN '0' || substring(stripped FROM 5)
               WHEN stripped LIKE '+84%' THEN '0' || substring(stripped FROM 4)
               ELSE stripped
           END AS normalized
    FROM (
        SELECT membership_id,
               regexp_replace(phone, '[\s.\-()]', '', 'g') AS stripped
        FROM membership_schema.membership
        WHERE phone IS NOT NULL
    ) AS s
) AS n
WHERE m.membership_id = n.membership_id
  AND m.phone IS DISTINCT FROM n.normalized;

CREATE UNIQUE INDEX uq_membership_phone
    ON membership_schema.membership (phone)
    WHERE phone IS NOT NULL;

-- 2) Mốc đồng bộ tên gần nhất từ Keycloak (MB-02 ghi khi SYNCED; NULL = chưa từng).
ALTER TABLE membership_schema.membership
    ADD COLUMN name_synced_at timestamptz;

-- 3) Audit riêng cho member (không dùng RoleChangeAudit, không lưu raw JWT).
CREATE TABLE membership_schema.member_profile_audit (
    audit_id uuid PRIMARY KEY,
    membership_id text NOT NULL,
    subject text NOT NULL,
    actor_membership_id text NOT NULL,
    actor_domain text NOT NULL,
    action text NOT NULL,
    before_first_name text,
    after_first_name text,
    before_last_name text,
    after_last_name text,
    before_phone text,
    after_phone text,
    reason text,
    name_change_seq bigint,
    sync_status text,
    correlation_id text,
    outbox_id uuid,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_member_profile_audit_actor_domain
        CHECK (actor_domain IN ('SYSTEM', 'CUSTOMER')),
    CONSTRAINT ck_member_profile_audit_action
        CHECK (action IN ('PROFILE_UPDATE', 'NAME_SYNC', 'NAME_SYNC_FAILED')),
    CONSTRAINT ck_member_profile_audit_sync_status
        CHECK (sync_status IS NULL OR sync_status IN ('PENDING', 'SYNCED', 'FAILED', 'SUPERSEDED'))
);

CREATE INDEX idx_member_profile_audit_member_created
    ON membership_schema.member_profile_audit (membership_id, created_at DESC);

-- 4) Outbox đổi tên: ghi cùng transaction Core (MB-03), poller xử lý ở MB-02.
CREATE TABLE membership_schema.member_name_change_outbox (
    outbox_id uuid PRIMARY KEY,
    membership_id text NOT NULL,
    subject text NOT NULL,
    name_change_seq bigint NOT NULL,
    old_first_name text,
    old_last_name text,
    new_first_name text NOT NULL,
    new_last_name text NOT NULL,
    status text NOT NULL DEFAULT 'PENDING',
    attempt_count int NOT NULL DEFAULT 0,
    next_attempt_at timestamptz,
    last_error text,
    actor_membership_id text NOT NULL,
    reason text,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    synced_at timestamptz,
    CONSTRAINT ck_member_name_change_seq_positive CHECK (name_change_seq > 0),
    CONSTRAINT ck_member_name_change_attempt_nonnegative CHECK (attempt_count >= 0),
    CONSTRAINT ck_member_name_change_status
        CHECK (status IN ('PENDING', 'SYNCED', 'FAILED', 'SUPERSEDED'))
);

CREATE UNIQUE INDEX uq_name_change_subject_seq
    ON membership_schema.member_name_change_outbox (subject, name_change_seq);

-- Chốt cuối cho quy tắc đang PENDING thì chặn yêu cầu đổi tên mới (409 ở MB-03).
CREATE UNIQUE INDEX uq_name_change_pending_subject
    ON membership_schema.member_name_change_outbox (subject)
    WHERE status = 'PENDING';

CREATE INDEX idx_name_change_outbox_poller
    ON membership_schema.member_name_change_outbox (next_attempt_at NULLS FIRST, created_at)
    WHERE status = 'PENDING';
