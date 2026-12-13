-- Complete the Flyway baseline for tables previously provisioned through Hibernate.
-- Existing installations retain all rows and column definitions.
CREATE SCHEMA IF NOT EXISTS workflow_schema;

CREATE TABLE IF NOT EXISTS workflow_schema.approval_requests (
    request_id varchar(255) PRIMARY KEY,
    request_key varchar(255) NOT NULL,
    merchant_id varchar(255),
    group_id varchar(255),
    store_id varchar(255),
    requester_membership_id varchar(255) NOT NULL,
    requester_user_id varchar(255) NOT NULL,
    command_type varchar(255) NOT NULL,
    proposal text NOT NULL,
    proposal_hash varchar(255) NOT NULL,
    policy_version varchar(255) NOT NULL,
    request_permission varchar(255) NOT NULL,
    approval_permission varchar(255) NOT NULL,
    created_at timestamptz NOT NULL,
    status varchar(255) NOT NULL,
    bound_resource varchar(255),
    result text,
    requester_domain varchar(255),
    requester_context text,
    source_evidence text,
    approval_mode varchar(255),
    approver_user_id varchar(255),
    approver_membership_id varchar(255),
    approver_context text,
    decision_ref varchar(255),
    decision varchar(255),
    decision_reason varchar(1000),
    correction_requested boolean NOT NULL DEFAULT false,
    claimed_by varchar(255),
    expires_at timestamptz,
    process_definition_key bigint,
    process_instance_key bigint,
    user_task_key bigint,
    version bigint,
    CONSTRAINT ck_approval_scope CHECK (
        (merchant_id IS NOT NULL AND group_id IS NULL)
        OR (merchant_id IS NULL AND group_id IS NOT NULL AND store_id IS NULL)
    )
);

CREATE TABLE IF NOT EXISTS workflow_schema.approval_events (
    event_id varchar(255) PRIMARY KEY,
    request_id varchar(255) NOT NULL,
    event_type varchar(255) NOT NULL,
    actor_user_id varchar(255) NOT NULL,
    actor_membership_id varchar(255) NOT NULL,
    evidence text NOT NULL,
    occurred_at timestamptz NOT NULL
);

CREATE TABLE IF NOT EXISTS workflow_schema.workflow_dispatch (
    delivery_id varchar(255) PRIMARY KEY,
    request_id varchar(255) NOT NULL,
    kind varchar(255) NOT NULL,
    status varchar(255) NOT NULL,
    lease_token varchar(255),
    lease_until timestamptz,
    next_attempt timestamptz,
    attempts integer NOT NULL,
    created_at timestamptz NOT NULL,
    version bigint
);

CREATE TABLE IF NOT EXISTS workflow_schema.workflow_inbox (
    message_id varchar(255) PRIMARY KEY,
    request_id varchar(255) NOT NULL,
    payload_hash varchar(255) NOT NULL,
    received_at timestamptz NOT NULL
);

CREATE TABLE IF NOT EXISTS notification_schema.notification_delivery_audit (
    audit_id varchar(255) PRIMARY KEY,
    delivery_id varchar(255) NOT NULL,
    action varchar(255) NOT NULL,
    actor varchar(255) NOT NULL,
    evidence_reference varchar(255),
    occurred_at timestamptz NOT NULL
);

CREATE TABLE IF NOT EXISTS notification_schema.mail_templates (
    template_id varchar(255) PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    store_id varchar(255),
    template_key varchar(255) NOT NULL,
    locale varchar(255) NOT NULL,
    clone_key varchar(255) NOT NULL,
    clone_source_version_id varchar(255) NOT NULL,
    active_version_id varchar(255),
    next_sequence bigint NOT NULL,
    retired boolean NOT NULL,
    version bigint
);

CREATE TABLE IF NOT EXISTS notification_schema.mail_template_versions (
    version_id varchar(255) PRIMARY KEY,
    template_id varchar(255) NOT NULL,
    sequence bigint NOT NULL,
    config jsonb NOT NULL,
    status varchar(255) NOT NULL,
    created_by varchar(255) NOT NULL,
    created_at timestamptz NOT NULL
);

CREATE TABLE IF NOT EXISTS notification_schema.mail_template_audit (
    audit_id varchar(255) PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    template_id varchar(255) NOT NULL,
    version_id varchar(255),
    action varchar(255) NOT NULL,
    actor_user_id varchar(255) NOT NULL,
    actor_membership_id varchar(255) NOT NULL,
    occurred_at timestamptz NOT NULL
);

CREATE INDEX IF NOT EXISTS ix_approval_source
    ON workflow_schema.approval_requests (command_type, proposal_hash, status);
CREATE INDEX IF NOT EXISTS ix_delivery_source
    ON notification_schema.notification_delivery (source_kind, source_id, delivery_id);
