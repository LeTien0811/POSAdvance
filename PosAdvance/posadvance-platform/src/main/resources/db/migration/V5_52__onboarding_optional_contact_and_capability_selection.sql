ALTER TABLE merchants_schema.merchant ALTER COLUMN legal_address DROP NOT NULL;
ALTER TABLE IF EXISTS store_schema.store
    ALTER COLUMN store_address DROP NOT NULL,
    ALTER COLUMN store_phone DROP NOT NULL;

CREATE TABLE group_schema.capability_selection (
    group_id varchar(255) NOT NULL REFERENCES group_schema.business_groups(group_id),
    capability varchar(32) NOT NULL CHECK (capability IN ('FINANCE', 'SALES', 'INVENTORY')),
    PRIMARY KEY (group_id, capability)
);

CREATE TABLE group_schema.capability_selection_audit (
    audit_id uuid PRIMARY KEY,
    group_id varchar(255) NOT NULL REFERENCES group_schema.business_groups(group_id),
    capability varchar(32) NOT NULL,
    selected boolean NOT NULL,
    changed_by varchar(255) NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX ix_capability_selection_audit_group
    ON group_schema.capability_selection_audit (group_id, occurred_at);
