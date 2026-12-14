-- Slot bootstrap dùng một lần cho Initial System Administrator và Independent Reviewer.
-- Không tạo SystemMembership ACTIVE bằng SQL; ràng buộc UNIQUE(claimed_subject) bảo đảm hai người độc lập.
CREATE TABLE IF NOT EXISTS admin_schema.system_bootstrap_slot (
    slot_code varchar(32) PRIMARY KEY
        CHECK (slot_code IN ('INITIAL_SYSTEM_ADMIN', 'INITIAL_REVIEWER')),
    state varchar(16) NOT NULL DEFAULT 'OPEN'
        CHECK (state IN ('OPEN', 'CLOSED')),
    claimed_subject varchar(128) NULL UNIQUE,
    claimed_membership_id uuid NULL UNIQUE,
    approval_evidence_hash varchar(64) NULL,
    activation_evidence_hash varchar(64) NULL,
    claimed_at timestamptz NULL,
    closed_at timestamptz NULL,
    CHECK (
        (state = 'OPEN' AND claimed_subject IS NULL AND claimed_membership_id IS NULL AND closed_at IS NULL)
        OR (state = 'CLOSED' AND claimed_subject IS NOT NULL AND claimed_membership_id IS NOT NULL
            AND approval_evidence_hash IS NOT NULL AND activation_evidence_hash IS NOT NULL
            AND claimed_at IS NOT NULL AND closed_at IS NOT NULL)
    )
);

INSERT INTO admin_schema.system_bootstrap_slot (slot_code, state)
VALUES ('INITIAL_SYSTEM_ADMIN', 'OPEN'),
       ('INITIAL_REVIEWER', 'OPEN')
ON CONFLICT (slot_code) DO NOTHING;
