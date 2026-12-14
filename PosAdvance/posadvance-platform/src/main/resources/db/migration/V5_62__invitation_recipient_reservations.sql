-- Lời mời Merchant/Store giữ chỗ cho membership đã xác minh token và email.
-- Bao gồm domain trong khóa ngoại để giữ đúng phạm vi của lời mời.
ALTER TABLE membership_schema.invitation
    ADD CONSTRAINT uq_invitation_domain_id UNIQUE (target_domain, invitation_id);

CREATE TABLE membership_schema.invitation_recipient (
    target_domain varchar(10) NOT NULL CHECK (target_domain IN ('MERCHANT', 'STORE')),
    invitation_id varchar(255) NOT NULL,
    membership_id varchar(255) NOT NULL REFERENCES membership_schema.membership(membership_id),
    verified_at timestamptz NOT NULL,
    PRIMARY KEY (target_domain, invitation_id),
    CONSTRAINT fk_invitation_recipient_invitation
        FOREIGN KEY (target_domain, invitation_id)
        REFERENCES membership_schema.invitation(target_domain, invitation_id) ON DELETE CASCADE
);

CREATE INDEX ix_invitation_recipient_membership ON membership_schema.invitation_recipient(membership_id);
