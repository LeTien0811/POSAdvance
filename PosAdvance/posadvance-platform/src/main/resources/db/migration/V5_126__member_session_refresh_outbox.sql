-- MB-05 commit 2: hàng đợi Core gọi Gateway làm mới JWT sau khi tên SYNCED.
-- Additive only. Dedupe theo correlation_id của lần sửa.
CREATE TABLE membership_schema.member_session_refresh_outbox (
    refresh_id uuid PRIMARY KEY,
    subject text NOT NULL,
    correlation_id text NOT NULL,
    name_change_seq bigint,
    status text NOT NULL DEFAULT 'PENDING',
    attempt_count int NOT NULL DEFAULT 0,
    next_attempt_at timestamptz,
    claimed_at timestamptz,
    claim_token uuid,
    last_error text,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT uq_session_refresh_correlation UNIQUE (correlation_id),
    CONSTRAINT ck_session_refresh_status CHECK (status IN ('PENDING', 'DONE', 'FAILED')),
    CONSTRAINT ck_session_refresh_attempt CHECK (attempt_count >= 0)
);

CREATE INDEX idx_session_refresh_due
    ON membership_schema.member_session_refresh_outbox (next_attempt_at NULLS FIRST, created_at)
    WHERE status = 'PENDING';
