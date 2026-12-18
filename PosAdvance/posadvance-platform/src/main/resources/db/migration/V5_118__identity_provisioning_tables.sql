CREATE SCHEMA IF NOT EXISTS identity_provisioning_schema;

CREATE TABLE identity_provisioning_schema.processed_events (
    id varchar(255) PRIMARY KEY,
    event_id varchar(255) NOT NULL UNIQUE,
    event_type varchar(255) NOT NULL,
    event_version integer,
    schema_version integer,
    source_service varchar(255),
    aggregate_type varchar(255),
    aggregate_id varchar(255),
    aggregate_version bigint,
    event_payload text NOT NULL,
    status varchar(255) NOT NULL,
    attempts integer NOT NULL,
    last_error text,
    topic varchar(255),
    partition_id integer,
    offset_value bigint,
    first_received_at timestamp(6) NOT NULL,
    last_attempt_at timestamp(6),
    processed_at timestamp(6)
);

CREATE TABLE identity_provisioning_schema.native_store_identity_attempt (
    operation_id varchar(255) PRIMARY KEY,
    keycloak_user_id varchar(255) NOT NULL,
    source_revision bigint NOT NULL,
    lease_token varchar(255) NOT NULL,
    role_required boolean NOT NULL,
    phase varchar(32) NOT NULL,
    mutation_completed boolean NOT NULL,
    observed_present boolean,
    provider_completed_at timestamptz,
    created_at timestamptz NOT NULL,
    updated_at timestamptz,
    version bigint NOT NULL
);
CREATE INDEX idx_identity_attempt_phase_updated
    ON identity_provisioning_schema.native_store_identity_attempt (phase, updated_at);
