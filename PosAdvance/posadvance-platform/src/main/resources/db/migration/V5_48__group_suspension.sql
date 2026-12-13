ALTER TABLE group_schema.business_groups
    ADD COLUMN suspension_source varchar(16),
    ADD COLUMN suspended_by varchar(255),
    ADD COLUMN suspension_reason varchar(1000),
    ADD COLUMN suspended_at timestamptz,
    ADD CONSTRAINT ck_group_suspension_source CHECK (
        suspension_source IS NULL OR (suspension_source IN ('OWNER', 'SYSTEM') AND status = 'INACTIVE'
            AND suspended_by IS NOT NULL AND suspension_reason IS NOT NULL AND suspended_at IS NOT NULL)
    );
CREATE TABLE group_schema.group_status_audit (
    audit_id uuid PRIMARY KEY,
    group_id varchar(255) NOT NULL REFERENCES group_schema.business_groups(group_id),
    from_status varchar(16),
    to_status varchar(16) NOT NULL,
    suspension_source varchar(16),
    actor_type varchar(16) NOT NULL,
    actor_id varchar(255) NOT NULL,
    reason varchar(1000) NOT NULL,
    occurred_at timestamptz NOT NULL
);

CREATE FUNCTION group_schema.prevent_group_status_audit_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'APPEND_ONLY_GROUP_STATUS_AUDIT';
END;
$$;
CREATE TRIGGER trg_group_status_audit_append_only
    BEFORE UPDATE OR DELETE ON group_schema.group_status_audit
    FOR EACH ROW EXECUTE FUNCTION group_schema.prevent_group_status_audit_mutation();

ALTER TABLE admin_schema.system_membership DROP CONSTRAINT ck_system_membership_type;
ALTER TABLE admin_schema.system_membership ADD CONSTRAINT ck_system_membership_type
    CHECK (membership_type IN ('SYSTEM_ADMIN','SYSTEM_OPERATOR','SYSTEM_AUDITOR','SYSTEM_MANAGER'));
