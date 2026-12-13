-- Existing workflow installations use Hibernate-managed tables.
ALTER TABLE IF EXISTS workflow_schema.approval_requests
    ADD COLUMN IF NOT EXISTS decision_reason varchar(1000);

ALTER TABLE IF EXISTS workflow_schema.approval_requests
    ALTER COLUMN merchant_id DROP NOT NULL,
    ADD COLUMN IF NOT EXISTS group_id varchar(255),
    ADD CONSTRAINT ck_approval_scope CHECK (
        (merchant_id IS NOT NULL AND group_id IS NULL)
        OR (merchant_id IS NULL AND group_id IS NOT NULL AND store_id IS NULL)
    );

ALTER TABLE IF EXISTS workflow_schema.approval_requests
    ADD COLUMN IF NOT EXISTS correction_requested boolean NOT NULL DEFAULT false;
ALTER TABLE membership_schema.member_working_renewal
    ADD COLUMN previous_renewal_id varchar(255) UNIQUE REFERENCES membership_schema.member_working_renewal(renewal_id);
