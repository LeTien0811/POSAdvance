-- ============================================================================
-- V5_28: Policy Manager Core Persistence Layer (5 Tables)
-- ============================================================================

CREATE SCHEMA IF NOT EXISTS policy_schema;

-- ----------------------------------------------------------------------------
-- TABLE 1: policy_definition
-- Represents identity, ownership, and merge semantics of a Policy.
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS policy_schema.policy_definition (
    policy_id UUID PRIMARY KEY,
    policy_code VARCHAR(128) NOT NULL,
    rule_type_code VARCHAR(128) NOT NULL,
    policy_kind VARCHAR(32) NOT NULL,
    owner_scope VARCHAR(32) NOT NULL,
    owner_id UUID NULL,
    created_by UUID NOT NULL,
    source_policy_id UUID NULL,
    description TEXT,
    merge_strategy VARCHAR(32) NOT NULL,
    mandatory BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT fk_policy_def_source FOREIGN KEY (source_policy_id)
        REFERENCES policy_schema.policy_definition(policy_id) ON DELETE RESTRICT,

    CONSTRAINT chk_policy_def_owner CHECK (
        (owner_scope = 'SYSTEM' AND owner_id IS NULL) OR
        (owner_scope IN ('MERCHANT', 'STORE') AND owner_id IS NOT NULL)
    ),

    CONSTRAINT chk_policy_def_source_not_self CHECK (
        source_policy_id IS NULL OR source_policy_id <> policy_id
    ),

    CONSTRAINT chk_policy_def_kind CHECK (
        policy_kind IN ('CONSTRAINT', 'CALCULATION', 'VALIDATION')
    ),

    CONSTRAINT chk_policy_def_owner_scope CHECK (
        owner_scope IN ('SYSTEM', 'MERCHANT', 'STORE')
    ),

    CONSTRAINT chk_policy_def_merge CHECK (
        merge_strategy IN ('REPLACE_ALLOWED', 'STRICTER_ONLY', 'INTERSECTION', 'NON_OVERRIDABLE')
    )
);

CREATE INDEX IF NOT EXISTS idx_policy_def_lookup 
    ON policy_schema.policy_definition (owner_scope, owner_id, policy_code);

CREATE INDEX IF NOT EXISTS idx_policy_def_code 
    ON policy_schema.policy_definition (policy_code);

CREATE INDEX IF NOT EXISTS idx_policy_def_source 
    ON policy_schema.policy_definition (source_policy_id);

     CREATE INDEX IF NOT EXISTS idx_policy_definition_created_by
ON policy_schema.policy_definition (created_by);

-- ----------------------------------------------------------------------------
-- TABLE 2: policy_version
-- Immutable versioned snapshot of configuration, formula, and effective dates.
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS policy_schema.policy_version (
    version_id UUID PRIMARY KEY,
    policy_id UUID NOT NULL,
    revision BIGINT NOT NULL DEFAULT 0,
    version_no INTEGER NOT NULL,
    based_on_source_version_id UUID NULL,
    status VARCHAR(32) NOT NULL,
    configuration JSONB NOT NULL DEFAULT '{}'::jsonb,
    parameter_schema_version INTEGER NOT NULL DEFAULT 1,
    formula_code VARCHAR(128) NULL,
    formula_version INTEGER NULL,
    created_by UUID NOT NULL,
    updated_by UUID NULL,
    effective_from TIMESTAMPTZ NULL,
    effective_to TIMESTAMPTZ NULL,
    content_hash VARCHAR(128) NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    submitted_at TIMESTAMPTZ NULL,
    approved_at TIMESTAMPTZ NULL,
    published_at TIMESTAMPTZ NULL,
    source_reference TEXT NULL,

    CONSTRAINT fk_policy_ver_policy FOREIGN KEY (policy_id)
        REFERENCES policy_schema.policy_definition(policy_id) ON DELETE RESTRICT,

    CONSTRAINT fk_policy_ver_source_ver FOREIGN KEY (based_on_source_version_id)
        REFERENCES policy_schema.policy_version(version_id) ON DELETE RESTRICT,

    CONSTRAINT uk_policy_version_policy_no UNIQUE (policy_id, version_no),

    CONSTRAINT chk_policy_version_no_positive CHECK (version_no >= 1),

    CONSTRAINT ck_policy_version_schema CHECK(parameter_schema_version >= 1),

    CONSTRAINT chk_policy_version_effective_range CHECK (
        effective_from IS NULL OR effective_to IS NULL OR effective_to > effective_from
    ),

    CONSTRAINT chk_policy_version_formula_pair CHECK (
        (formula_code IS NULL AND formula_version IS NULL) OR
        (formula_code IS NOT NULL AND formula_version IS NOT NULL)
    ),

    CONSTRAINT chk_policy_version_status CHECK (
        status IN ('DRAFT', 'PENDING_APPROVAL', 'APPROVED', 'PUBLISHED', 'REJECTED', 'RETIRED')
    )
);

CREATE INDEX IF NOT EXISTS idx_policy_ver_policy_status 
    ON policy_schema.policy_version (policy_id, status);

CREATE INDEX IF NOT EXISTS idx_policy_ver_effective 
    ON policy_schema.policy_version (policy_id, effective_from, effective_to);

CREATE INDEX IF NOT EXISTS idx_policy_ver_source_ver 
    ON policy_schema.policy_version (based_on_source_version_id);

    CREATE INDEX IF NOT EXISTS idx_policy_version_created_by
ON policy_schema.policy_version (created_by);

CREATE INDEX IF NOT EXISTS idx_policy_version_updated_by
ON policy_schema.policy_version (updated_by)
WHERE updated_by IS NOT NULL;

-- ----------------------------------------------------------------------------
-- TABLE 3: policy_assignment
-- Target scope assignment of Policy to Merchant or individual Store.
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS policy_schema.policy_assignment (
    assignment_id UUID PRIMARY KEY,
    policy_id UUID NOT NULL,
    merchant_id UUID NOT NULL,
    target_scope VARCHAR(32) NOT NULL,
    target_store_id UUID NULL,
    binding_mode VARCHAR(32) NOT NULL,
    pinned_version_id UUID NULL,
    status VARCHAR(32) NOT NULL,
    effective_from TIMESTAMPTZ NULL,
    effective_to TIMESTAMPTZ NULL,
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_by UUID NULL,
    updated_at TIMESTAMPTZ NULL,

    CONSTRAINT fk_policy_assign_policy FOREIGN KEY (policy_id)
        REFERENCES policy_schema.policy_definition(policy_id) ON DELETE RESTRICT,

    CONSTRAINT fk_policy_assign_pinned_ver FOREIGN KEY (pinned_version_id)
        REFERENCES policy_schema.policy_version(version_id) ON DELETE RESTRICT,

    CONSTRAINT chk_policy_assign_target_scope CHECK (
        (target_scope = 'MERCHANT' AND target_store_id IS NULL) OR
        (target_scope = 'STORE' AND target_store_id IS NOT NULL)
    ),

    CONSTRAINT chk_policy_assign_binding_mode CHECK (
        (binding_mode = 'PINNED_VERSION' AND pinned_version_id IS NOT NULL) OR
        (binding_mode = 'FOLLOW_PUBLISHED' AND pinned_version_id IS NULL)
    ),

    CONSTRAINT chk_policy_assign_effective_range CHECK (
        effective_from IS NULL OR effective_to IS NULL OR effective_to > effective_from
    ),

    CONSTRAINT chk_policy_assign_scope_enum CHECK (
        target_scope IN ('MERCHANT', 'STORE')
    ),

    CONSTRAINT chk_policy_assign_binding_enum CHECK (
        binding_mode IN ('FOLLOW_PUBLISHED', 'PINNED_VERSION')
    ),

    CONSTRAINT chk_policy_assign_status_enum CHECK (
        status IN ('ENABLED', 'DISABLED')
    )
);

CREATE INDEX IF NOT EXISTS idx_policy_assign_merchant_scope 
    ON policy_schema.policy_assignment (merchant_id, target_scope, target_store_id, status);

CREATE INDEX IF NOT EXISTS idx_policy_assign_policy 
    ON policy_schema.policy_assignment (policy_id, status);

CREATE INDEX IF NOT EXISTS idx_policy_assign_pinned_ver 
    ON policy_schema.policy_assignment (pinned_version_id);

-- ----------------------------------------------------------------------------
-- TABLE 4: policy_approval_history
-- Records governance approvals / rejections with cryptographic content hash.
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS policy_schema.policy_approval_history (
    approval_id UUID PRIMARY KEY,
    version_id UUID NOT NULL,
    actor_id UUID NOT NULL,
    decision VARCHAR(32) NOT NULL,
    reason TEXT NULL,
    approved_content_hash VARCHAR(128) NOT NULL,
    decided_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT fk_policy_approval_version FOREIGN KEY (version_id)
        REFERENCES policy_schema.policy_version(version_id) ON DELETE RESTRICT,

    CONSTRAINT chk_policy_approval_decision CHECK (
        decision IN ('APPROVED', 'REJECTED')
    )
);

CREATE INDEX IF NOT EXISTS idx_policy_approval_ver_time 
    ON policy_schema.policy_approval_history (version_id, decided_at DESC);

CREATE INDEX IF NOT EXISTS idx_policy_approval_actor 
    ON policy_schema.policy_approval_history (actor_id, decided_at DESC);

-- ----------------------------------------------------------------------------
-- TABLE 5: policy_audit_event
-- Append-only audit log of administrative and lifecycle mutations.
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS policy_schema.policy_audit_event (
    audit_id UUID PRIMARY KEY,
    policy_id UUID NOT NULL,
    version_id UUID NULL,
    assignment_id UUID NULL,
    event_type VARCHAR(64) NOT NULL,
    actor_id UUID NULL,
    before_data JSONB NULL,
    after_data JSONB NULL,
    reason TEXT NULL,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT fk_policy_audit_policy FOREIGN KEY (policy_id)
        REFERENCES policy_schema.policy_definition(policy_id) ON DELETE RESTRICT,

    CONSTRAINT fk_policy_audit_version FOREIGN KEY (version_id)
        REFERENCES policy_schema.policy_version(version_id) ON DELETE RESTRICT,

    CONSTRAINT fk_policy_audit_assignment FOREIGN KEY (assignment_id)
        REFERENCES policy_schema.policy_assignment(assignment_id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_policy_audit_policy_time 
    ON policy_schema.policy_audit_event (policy_id, occurred_at DESC);

CREATE INDEX IF NOT EXISTS idx_policy_audit_ver_time 
    ON policy_schema.policy_audit_event (version_id, occurred_at DESC);

CREATE INDEX IF NOT EXISTS idx_policy_audit_assign_time 
    ON policy_schema.policy_audit_event (assignment_id, occurred_at DESC);

CREATE INDEX IF NOT EXISTS idx_policy_audit_event_time 
    ON policy_schema.policy_audit_event (event_type, occurred_at DESC);

-- Grant privileges to application user if present
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'runfirst_app') THEN
        GRANT USAGE ON SCHEMA policy_schema TO runfirst_app;
        GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA policy_schema TO runfirst_app;
    END IF;
END $$;


CREATE TABLE policy_schema.policy_version_parameter (
    version_parameter_id UUID PRIMARY KEY,
    version_id UUID NOT NULL,
    parameter_key VARCHAR(128) NOT NULL,

    value_decimal NUMERIC(24, 8),
    value_boolean BOOLEAN,
    value_text TEXT NULL,
    value_unit VARCHAR(32),

    CONSTRAINT uk_policy_version_parameter
        UNIQUE (version_id, parameter_key),

    CONSTRAINT fk_policy_version_parameter
        FOREIGN KEY (version_id)
        REFERENCES policy_schema.policy_version(version_id)
        ON DELETE RESTRICT,

    CONSTRAINT ck_policy_parameter_one_value
        CHECK (
            num_nonnulls(
                value_decimal,
                value_boolean,
                value_text
            ) = 1
        ),

    CONSTRAINT ck_policy_parameter_unit
        CHECK (
            value_unit IS NULL
            OR value_decimal IS NOT NULL
        )
);