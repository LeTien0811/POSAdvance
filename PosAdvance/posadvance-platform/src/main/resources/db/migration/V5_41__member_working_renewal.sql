CREATE TABLE membership_schema.member_working_renewal (
    renewal_id varchar(255) PRIMARY KEY,
    member_id varchar(255) NOT NULL REFERENCES membership_schema.membership(membership_id),
    working_id varchar(255) NOT NULL REFERENCES membership_schema.member_working_context(working_id),
    working_space_id varchar(255) NOT NULL,
    working_scope varchar(16) NOT NULL CHECK (working_scope IN ('GROUP', 'MERCHANT', 'STORE')),
    time_zone_id varchar(64) NOT NULL,
    role_id varchar(255) NOT NULL,
    working_start date NOT NULL,
    working_end date NOT NULL,
    description varchar(2000),
    created_by varchar(255) NOT NULL,
    decided_by varchar(255),
    decision_reason varchar(1000),
    content_hash varchar(64),
    content_revision bigint NOT NULL CHECK (content_revision > 0),
    signed_revision bigint,
    submitted_at timestamptz,
    signed_at timestamptz,
    decided_at timestamptz,
    applied_at timestamptz,
    new_working_id varchar(255) UNIQUE REFERENCES membership_schema.member_working_context(working_id),
    status varchar(32) NOT NULL CHECK (status IN
        ('DRAFT', 'PENDING_SIGNATURE', 'PENDING_APPROVAL', 'APPROVED', 'REJECTED', 'CANCELLED', 'APPLIED')),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    version bigint NOT NULL,
    CONSTRAINT ck_renewal_dates CHECK (working_end > working_start),
    CONSTRAINT ck_renewal_signed CHECK (status NOT IN ('PENDING_APPROVAL', 'APPROVED', 'APPLIED')
        OR (signed_at IS NOT NULL AND content_hash IS NOT NULL AND signed_revision IS NOT NULL
            AND signed_revision = content_revision)),
    CONSTRAINT ck_renewal_applied CHECK ((status = 'APPLIED') = (new_working_id IS NOT NULL AND applied_at IS NOT NULL))
);

CREATE UNIQUE INDEX uq_renewal_live_work
    ON membership_schema.member_working_renewal(working_id)
    WHERE status IN ('DRAFT', 'PENDING_SIGNATURE', 'PENDING_APPROVAL', 'APPROVED', 'APPLIED');
CREATE INDEX idx_renewal_member_history
    ON membership_schema.member_working_renewal(member_id, created_at DESC);
CREATE INDEX idx_renewal_scheduled
    ON membership_schema.member_working_renewal(time_zone_id, working_start, renewal_id)
    WHERE status = 'APPROVED';
