-- A staged rollout requires the canonical Store table before it can accept optional contact fields.
ALTER TABLE store_schema.store
    ALTER COLUMN store_address DROP NOT NULL,
    ALTER COLUMN store_phone DROP NOT NULL;

CREATE TABLE group_schema.capability_configuration (
    group_id varchar(255) NOT NULL REFERENCES group_schema.business_groups(group_id),
    capability varchar(32) NOT NULL CHECK (capability IN ('FINANCE', 'SALES', 'INVENTORY')),
    enabled boolean NOT NULL,
    PRIMARY KEY (group_id, capability)
);

CREATE TABLE group_schema.capability_configuration_audit (
    audit_id uuid PRIMARY KEY,
    group_id varchar(255) NOT NULL REFERENCES group_schema.business_groups(group_id),
    capability varchar(32) NOT NULL,
    enabled boolean NOT NULL,
    changed_by varchar(255) NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE merchants_schema.group_setup_receipt (
    issuer varchar(255) NOT NULL,
    subject varchar(255) NOT NULL,
    request_key uuid NOT NULL,
    request_hash char(64) NOT NULL,
    group_id varchar(255) NOT NULL,
    merchant_id varchar(255) NOT NULL,
    store_id varchar(255) NOT NULL,
    working_id varchar(255) NOT NULL,
    completed_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (issuer, subject, request_key)
);
