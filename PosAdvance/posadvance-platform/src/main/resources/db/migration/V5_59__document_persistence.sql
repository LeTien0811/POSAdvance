-- Schema Document do module Document sở hữu. Không ghi đè bảng đã tạo bởi Hibernate.
CREATE SCHEMA IF NOT EXISTS document_schema;

CREATE TABLE document_schema.business_document (
    document_id varchar(255) PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    store_id varchar(255),
    source_module varchar(255) NOT NULL,
    source_type varchar(255) NOT NULL,
    source_id varchar(255) NOT NULL,
    source_revision varchar(255) NOT NULL,
    source_operation_id varchar(255),
    document_type varchar(255) NOT NULL,
    purpose varchar(255) NOT NULL,
    template_version_id varchar(255) NOT NULL,
    document_number varchar(255),
    numbering_scope_key varchar(255),
    document_date date NOT NULL,
    accounting_date date,
    data_snapshot jsonb NOT NULL,
    snapshot_hash varchar(64) NOT NULL,
    status varchar(255) NOT NULL,
    created_by varchar(255),
    approved_by varchar(255),
    approval_receipt_id varchar(255),
    created_at timestamptz NOT NULL,
    confirmed_at timestamptz,
    issued_at timestamptz,
    version bigint NOT NULL
);

CREATE TABLE document_schema.document_audit (
    audit_id varchar(255) PRIMARY KEY,
    merchant_id varchar(255),
    store_id varchar(255),
    resource_type varchar(255) NOT NULL,
    resource_id varchar(255) NOT NULL,
    document_id varchar(255),
    actor_type varchar(255) NOT NULL,
    actor_membership_id varchar(255),
    actor_assignment_domain varchar(255),
    actor_assignment_id varchar(255),
    action varchar(255) NOT NULL,
    reason text,
    before_ref jsonb,
    after_ref jsonb,
    approval_receipt_id varchar(255),
    trace_id varchar(255),
    occurred_at timestamptz NOT NULL
);

CREATE TABLE document_schema.document_file (
    file_id varchar(255) PRIMARY KEY,
    document_id varchar(255),
    template_owner_scope varchar(255),
    template_owner_id varchar(255),
    format varchar(255) NOT NULL,
    purpose varchar(255) NOT NULL,
    storage_key varchar(255) NOT NULL,
    original_filename varchar(255),
    content_type varchar(255) NOT NULL,
    byte_size bigint,
    sha256 varchar(64),
    snapshot_hash varchar(64),
    status varchar(255) NOT NULL,
    created_by varchar(255),
    created_at timestamptz NOT NULL,
    ready_at timestamptz,
    expires_at timestamptz,
    version bigint NOT NULL
);

CREATE TABLE document_schema.document_job (
    job_id varchar(255) PRIMARY KEY,
    document_id varchar(255) NOT NULL,
    template_version_id varchar(255) NOT NULL,
    snapshot_hash varchar(64) NOT NULL,
    format varchar(255) NOT NULL,
    purpose varchar(255) NOT NULL,
    status varchar(255) NOT NULL,
    attempts integer NOT NULL,
    next_attempt_at timestamptz,
    lease_until timestamptz,
    output_file_id varchar(255),
    last_error_code varchar(255),
    created_at timestamptz NOT NULL,
    updated_at timestamptz,
    version bigint NOT NULL
);

CREATE TABLE document_schema.document_relation (
    relation_id varchar(255) PRIMARY KEY,
    document_id varchar(255) NOT NULL,
    related_document_id varchar(255) NOT NULL,
    relation_type varchar(255) NOT NULL,
    source_operation_id varchar(255),
    created_by varchar(255),
    created_at timestamptz NOT NULL
);

CREATE TABLE document_schema.document_template (
    template_id varchar(255) PRIMARY KEY,
    code varchar(255) NOT NULL,
    name varchar(255) NOT NULL,
    document_type varchar(255) NOT NULL,
    owner_scope varchar(255) NOT NULL,
    owner_id varchar(255),
    accounting_regime varchar(255),
    status varchar(255) NOT NULL,
    created_by varchar(255),
    created_at timestamptz NOT NULL,
    updated_at timestamptz,
    version bigint NOT NULL
);

CREATE TABLE document_schema.document_template_version (
    version_id varchar(255) PRIMARY KEY,
    template_id varchar(255) NOT NULL,
    version_number integer NOT NULL,
    file_id varchar(255) NOT NULL,
    sha256 varchar(64) NOT NULL,
    schema jsonb NOT NULL,
    mapping jsonb NOT NULL,
    legal_reference text,
    effective_from date,
    effective_to date,
    approval_status varchar(255) NOT NULL,
    approval_receipt_id varchar(255),
    created_by varchar(255),
    approved_by varchar(255),
    approved_at timestamptz,
    created_at timestamptz NOT NULL,
    version bigint NOT NULL
);
