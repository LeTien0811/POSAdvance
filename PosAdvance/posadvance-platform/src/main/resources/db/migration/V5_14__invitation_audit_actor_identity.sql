-- An invitation recipient may not have a Membership yet. Do not fabricate one in audit.
-- Existing records remain immutable and retain their original actor identifier.
ALTER TABLE authorization_schema.role_change_audit ALTER COLUMN actor_membership_id DROP NOT NULL;
ALTER TABLE authorization_schema.role_change_audit ADD COLUMN actor_identity_id varchar(255);
ALTER TABLE authorization_schema.role_change_audit ADD COLUMN actor_kind varchar(20) NOT NULL DEFAULT 'LEGACY';
ALTER TABLE authorization_schema.role_change_audit ADD CONSTRAINT role_audit_actor_kind_check
 CHECK (actor_kind IN ('LEGACY','MEMBERSHIP','IDENTITY','SYSTEM'));

CREATE INDEX idx_role_audit_scope_role ON authorization_schema.role_change_audit (merchant_id, role_id, created_at DESC);
CREATE INDEX idx_role_audit_scope_member ON authorization_schema.role_change_audit (merchant_id, target_membership_id, created_at DESC);
