-- DRAFT FLYWAY VERSION. Ensure V5_29 is unused in YOUR actual PosAdvance repository.
-- No destructive operations, no migration of Merchant membership, no creation of admin user identity.
CREATE SCHEMA IF NOT EXISTS admin_schema;

CREATE TABLE admin_schema.system_membership (
    id UUID PRIMARY KEY,
    keycloak_user_id VARCHAR(128) NOT NULL UNIQUE,
    membership_type VARCHAR(32) NOT NULL,
    status VARCHAR(16) NOT NULL,
    revision BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by VARCHAR(128) NOT NULL,
    updated_by VARCHAR(128) NOT NULL,
    CONSTRAINT ck_system_membership_type CHECK (membership_type IN ('SYSTEM_ADMIN','SYSTEM_OPERATOR','SYSTEM_AUDITOR')),
    CONSTRAINT ck_system_membership_status CHECK (status IN ('ACTIVE','INACTIVE'))
);
CREATE INDEX idx_system_membership_status ON admin_schema.system_membership(status);

-- A single row is used as a transactional mutex for last-admin and concurrent provisioning checks.
CREATE TABLE admin_schema.system_membership_guard (
    guard_id INTEGER PRIMARY KEY CHECK (guard_id = 1)
);
INSERT INTO admin_schema.system_membership_guard(guard_id) VALUES (1);

CREATE TABLE admin_schema.platform_setting (
    setting_key VARCHAR(128) PRIMARY KEY,
    value_type VARCHAR(16) NOT NULL,
    value_text VARCHAR(512) NOT NULL,
    revision BIGINT NOT NULL DEFAULT 0,
    updated_by VARCHAR(128) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ck_platform_setting_type CHECK (value_type IN ('BOOLEAN','INTEGER','TEXT'))
);
INSERT INTO admin_schema.platform_setting(setting_key,value_type,value_text,updated_by)
VALUES ('MERCHANT_SIGNUP_ENABLED','BOOLEAN','false','SYSTEM_MIGRATION'),
       ('SUPPORT_ACCESS_MAX_MINUTES','INTEGER','60','SYSTEM_MIGRATION'),
       ('MAINTENANCE_BANNER','TEXT','','SYSTEM_MIGRATION');

CREATE TABLE admin_schema.support_access_request (
    id UUID PRIMARY KEY,
    target_merchant_id VARCHAR(128) NOT NULL,
    action VARCHAR(64) NOT NULL,
    purpose VARCHAR(500) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(20) NOT NULL,
    requester_user_id VARCHAR(128) NOT NULL,
    requester_membership_id UUID NOT NULL REFERENCES admin_schema.system_membership(id),
    reviewer_user_id VARCHAR(128),
    decision_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    decided_at TIMESTAMPTZ,
    revision BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_support_action CHECK (action = 'MERCHANT_VIEW'),
    CONSTRAINT ck_support_status CHECK (status IN ('PENDING','APPROVED','DENIED','REVOKED')),
    CONSTRAINT ck_support_expiry CHECK (expires_at > created_at)
);
CREATE INDEX idx_support_actor_status ON admin_schema.support_access_request(requester_user_id,status);
CREATE INDEX idx_support_target_expiry ON admin_schema.support_access_request(target_merchant_id,expires_at);

CREATE TABLE admin_schema.admin_audit_event (
    id UUID PRIMARY KEY,
    event_type VARCHAR(96) NOT NULL,
    actor_user_id VARCHAR(128) NOT NULL,
    actor_membership_id UUID NOT NULL,
    target_type VARCHAR(64) NOT NULL,
    target_id VARCHAR(128) NOT NULL,
    reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_admin_audit_created ON admin_schema.admin_audit_event(created_at DESC);
CREATE INDEX idx_admin_audit_target ON admin_schema.admin_audit_event(target_type,target_id,created_at DESC);

-- Intentionally NO merchant_id in system_membership.
-- Intentionally NO Keycloak identity copy, no Role/Permission or Merchant table.
-- Secure initial SystemMembership provisioning must occur via an operator-controlled bootstrap,
-- NOT by an anonymous setup REST endpoint or automatic seeded System Admin account.
