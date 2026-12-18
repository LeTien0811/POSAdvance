-- MB-02: cột claim cho poller đồng bộ tên + correlation_id để ghi audit.
ALTER TABLE membership_schema.member_name_change_outbox
    ADD COLUMN claimed_at timestamptz,
    ADD COLUMN claim_token uuid,
    ADD COLUMN correlation_id text;
