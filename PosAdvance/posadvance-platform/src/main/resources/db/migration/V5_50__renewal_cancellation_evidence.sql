ALTER TABLE membership_schema.member_working_renewal
    ADD COLUMN cancelled_by varchar(255),
    ADD COLUMN cancellation_reason varchar(1000),
    ADD COLUMN cancelled_at timestamptz,
    ADD CONSTRAINT ck_renewal_cancellation_evidence CHECK (
        (cancelled_by IS NULL AND cancellation_reason IS NULL AND cancelled_at IS NULL)
        OR (status = 'CANCELLED' AND cancelled_by IS NOT NULL AND cancellation_reason IS NOT NULL
            AND cancelled_at IS NOT NULL)
    );
