ALTER TABLE membership_schema.member_working_context
    ADD COLUMN invitation_domain varchar(16),
    ADD CONSTRAINT ck_working_invitation_domain
        CHECK (invitation_domain IN ('MERCHANT', 'STORE', 'GROUP'));

ALTER TABLE membership_schema.invitation
    ADD COLUMN accepted_working_id varchar(255),
    ADD CONSTRAINT fk_invitation_accepted_working
        FOREIGN KEY (accepted_working_id) REFERENCES membership_schema.member_working_context (working_id),
    ADD CONSTRAINT uq_invitation_accepted_working UNIQUE (accepted_working_id);
