CREATE TABLE group_schema.group_profile_audit (
    audit_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    group_id varchar(255) NOT NULL REFERENCES group_schema.business_groups(group_id),
    changed_by varchar(255) NOT NULL,
    previous_name varchar(255) NOT NULL,
    new_name varchar(255) NOT NULL,
    changed_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX idx_group_profile_audit_group
    ON group_schema.group_profile_audit(group_id, changed_at);
