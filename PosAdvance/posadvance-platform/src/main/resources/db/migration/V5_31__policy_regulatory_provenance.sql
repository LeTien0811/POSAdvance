-- Forward-only PM-15 storage. No legal approvals, fixtures, permission grants or backfill.
-- Structured reference registration is separate from legacy policy_version.source_reference TEXT.
CREATE TABLE policy_schema.regulatory_source_reference (
    id UUID PRIMARY KEY,
    policy_version_id UUID NOT NULL REFERENCES policy_schema.policy_version(version_id) ON DELETE RESTRICT,
    registered_owner_scope VARCHAR(16) NOT NULL,
    registered_owner_id UUID,
    domain_owner VARCHAR(64) NOT NULL CHECK (btrim(domain_owner) <> ''),
    document_title VARCHAR(500) NOT NULL CHECK (btrim(document_title) <> ''),
    publisher VARCHAR(300) NOT NULL CHECK (btrim(publisher) <> ''),
    document_number VARCHAR(200),
    source_url VARCHAR(2048),
    document_ref VARCHAR(500),
    retrieved_at TIMESTAMPTZ NOT NULL,
    effective_from TIMESTAMPTZ,
    effective_to TIMESTAMPTZ,
    jurisdiction VARCHAR(128) NOT NULL CHECK (btrim(jurisdiction) <> ''),
    verification_status VARCHAR(16) NOT NULL DEFAULT 'UNVERIFIED',
    verified_by UUID,
    verified_at TIMESTAMPTZ,
    supersedes_reference_id UUID REFERENCES policy_schema.regulatory_source_reference(id) ON DELETE RESTRICT,
    registered_by UUID NOT NULL,
    registered_at TIMESTAMPTZ NOT NULL,
    policy_revision_at_registration BIGINT NOT NULL CHECK (policy_revision_at_registration >= 0),
    policy_hash_at_registration VARCHAR(71) NOT NULL CHECK (policy_hash_at_registration ~ '^sha256:[a-f0-9]{64}$'),
    registration_authority_evidence_hash VARCHAR(71) NOT NULL CHECK (registration_authority_evidence_hash ~ '^sha256:[a-f0-9]{64}$'),
    idempotency_key VARCHAR(128) NOT NULL CHECK (btrim(idempotency_key) <> ''),
    idempotency_intent_hash VARCHAR(71) NOT NULL CHECK (idempotency_intent_hash ~ '^sha256:[a-f0-9]{64}$'),
    CONSTRAINT ck_reg_source_owner CHECK (
        (registered_owner_scope = 'MERCHANT' AND registered_owner_id IS NOT NULL)
        OR (registered_owner_scope = 'SYSTEM' AND registered_owner_id IS NULL)),
    CONSTRAINT ck_reg_source_locator CHECK (nullif(btrim(source_url), '') IS NOT NULL OR nullif(btrim(document_ref), '') IS NOT NULL),
    CONSTRAINT ck_reg_source_period CHECK (effective_from IS NULL OR effective_to IS NULL OR effective_to > effective_from),
    CONSTRAINT ck_reg_source_status CHECK (
        (verification_status = 'UNVERIFIED' AND verified_by IS NULL AND verified_at IS NULL)
        OR (verification_status = 'VERIFIED' AND verified_by IS NOT NULL AND verified_at IS NOT NULL)),
    CONSTRAINT ck_reg_source_no_self_supersession CHECK (supersedes_reference_id IS NULL OR supersedes_reference_id <> id)
);
CREATE UNIQUE INDEX uq_reg_source_request ON policy_schema.regulatory_source_reference
    (registered_owner_id, idempotency_key) WHERE registered_owner_scope = 'MERCHANT';
CREATE UNIQUE INDEX uq_reg_source_system_request ON policy_schema.regulatory_source_reference
    (idempotency_key) WHERE registered_owner_scope = 'SYSTEM';
CREATE INDEX idx_reg_source_version ON policy_schema.regulatory_source_reference (policy_version_id, registered_at DESC, id DESC);
CREATE INDEX idx_reg_source_supersedes ON policy_schema.regulatory_source_reference (supersedes_reference_id);

-- Independent assertion representation only. No invented Source/Version association or approval workflow.
CREATE TABLE policy_schema.regulatory_domain_assertion (
    id UUID PRIMARY KEY,
    owner_scope VARCHAR(16) NOT NULL,
    owner_id UUID,
    rule_type_code VARCHAR(128) NOT NULL CHECK (btrim(rule_type_code) <> ''),
    domain_owner VARCHAR(64) NOT NULL CHECK (btrim(domain_owner) <> ''),
    applicability_notes VARCHAR(4000) NOT NULL,
    source_section VARCHAR(500),
    evidence_status VARCHAR(16) NOT NULL DEFAULT 'UNVERIFIED' CHECK (evidence_status = 'UNVERIFIED'),
    approved_interpretation_version VARCHAR(128),
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_reg_assert_owner CHECK ((owner_scope = 'MERCHANT' AND owner_id IS NOT NULL)
        OR (owner_scope = 'SYSTEM' AND owner_id IS NULL)),
    CONSTRAINT ck_reg_assert_no_unapproved_interpretation CHECK (approved_interpretation_version IS NULL)
);
CREATE INDEX idx_reg_assert_scope ON policy_schema.regulatory_domain_assertion
    (owner_scope, owner_id, domain_owner, rule_type_code, created_at DESC, id DESC);

-- Current implementation only INSERTs source records and READs assertions.
-- Verification/rejection/supersession/assertion approval need separate reviewed forward-only contracts.
