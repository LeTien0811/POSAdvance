-- MB-05 commit 3: hàng đợi mail sửa hộ, tách theo trường thành công.
-- Additive only. SĐT chỉ lưu dạng đã che; dedupe (correlation_id, field_kind).
ALTER TABLE membership_schema.member_name_change_outbox
    ADD COLUMN IF NOT EXISTS actor_domain text NOT NULL DEFAULT 'SYSTEM';

CREATE TABLE membership_schema.member_profile_mail_queue (
    mail_id uuid PRIMARY KEY,
    correlation_id text NOT NULL,
    field_kind text NOT NULL,
    membership_id text NOT NULL,
    recipient_email text NOT NULL,
    member_name text,
    actor_display text NOT NULL,
    before_value text,
    after_value text,
    reason text,
    status text NOT NULL DEFAULT 'PENDING',
    attempt_count int NOT NULL DEFAULT 0,
    next_attempt_at timestamptz,
    claimed_at timestamptz,
    claim_token uuid,
    last_error text,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uq_profile_mail_correlation_field UNIQUE (correlation_id, field_kind),
    CONSTRAINT ck_profile_mail_field CHECK (field_kind IN ('PHONE', 'NAME')),
    CONSTRAINT ck_profile_mail_status CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    CONSTRAINT ck_profile_mail_attempt CHECK (attempt_count >= 0)
);

CREATE INDEX idx_profile_mail_due
    ON membership_schema.member_profile_mail_queue (next_attempt_at NULLS FIRST, created_at)
    WHERE status = 'PENDING';
