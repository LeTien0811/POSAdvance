CREATE TABLE membership_schema.invitation_draft (
    draft_id varchar(255) PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    store_id varchar(255),
    created_by varchar(255) NOT NULL REFERENCES membership_schema.membership(membership_id),
    status varchar(16) NOT NULL CHECK (status IN ('DRAFT', 'SENT', 'CANCELLED')),
    payload jsonb NOT NULL,
    sent_invitation_id varchar(255) UNIQUE REFERENCES membership_schema.invitation(invitation_id),
    version bigint NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK ((status = 'SENT') = (sent_invitation_id IS NOT NULL))
);
