CREATE TABLE membership_schema.group_invitation (
    invitation_id varchar(255) PRIMARY KEY,
    group_id varchar(255) NOT NULL,
    issuer_id varchar(255) NOT NULL REFERENCES membership_schema.membership(membership_id),
    email varchar(255) NOT NULL,
    first_name varchar(255) NOT NULL,
    role_id varchar(255) NOT NULL,
    working_start date NOT NULL,
    working_end date,
    zone_id varchar(64) NOT NULL,
    status varchar(16) NOT NULL CHECK (status IN ('DRAFT','PENDING','ACCEPTED','DECLINED','REVOKED','EXPIRED')),
    version bigint NOT NULL DEFAULT 0,
    approval_id varchar(255),
    approval_hash varchar(64),
    generation varchar(255),
    token_hash varchar(64),
    expires_at timestamptz,
    accepted_working_id varchar(255) UNIQUE REFERENCES membership_schema.member_working_context(working_id),
    accepted_member_id varchar(255) REFERENCES membership_schema.membership(membership_id),
    CHECK (working_end IS NULL OR working_end > working_start),
    CHECK (status <> 'PENDING' OR (approval_id IS NOT NULL AND approval_hash IS NOT NULL
        AND generation IS NOT NULL AND token_hash IS NOT NULL AND expires_at IS NOT NULL)),
    CHECK ((status = 'ACCEPTED') = (accepted_working_id IS NOT NULL AND accepted_member_id IS NOT NULL))
);
CREATE INDEX ix_group_invitation_email ON membership_schema.group_invitation(lower(email), expires_at)
    WHERE status = 'PENDING';
CREATE INDEX ix_group_invitation_search ON membership_schema.group_invitation(group_id, invitation_id);
CREATE INDEX ix_group_invitation_role ON membership_schema.group_invitation(role_id)
    WHERE status IN ('DRAFT','PENDING');
CREATE UNIQUE INDEX uq_group_pending_invitation_email ON membership_schema.group_invitation(group_id, email)
    WHERE status = 'PENDING';
