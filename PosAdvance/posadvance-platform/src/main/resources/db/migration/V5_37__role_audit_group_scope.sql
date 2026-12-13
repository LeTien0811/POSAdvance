ALTER TABLE authorization_schema.role_change_audit
    ADD COLUMN IF NOT EXISTS group_id varchar(255);
CREATE INDEX IF NOT EXISTS idx_role_audit_group_time
    ON authorization_schema.role_change_audit(group_id, created_at);
