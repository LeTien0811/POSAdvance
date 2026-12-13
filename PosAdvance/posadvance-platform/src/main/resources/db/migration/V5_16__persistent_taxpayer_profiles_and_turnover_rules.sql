-- FOR REVIEW ONLY. Do not apply to the historical sandbox without separate approval.
-- Requires DBA permission for btree_gist. No historical Order/Payment/snapshot updates.
-- Legal approval workflow is intentionally not supplied by TAX_CREATE/TAX_UPDATE.
CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE accounting_schema.taxpayer_profile_versions (
    profile_version_id varchar(64) PRIMARY KEY,
    merchant_id varchar(50) NOT NULL CHECK (btrim(merchant_id) <> ''),
    version_number varchar(64) NOT NULL,
    taxpayer_id varchar(64) NOT NULL CHECK (btrim(taxpayer_id) <> ''),
    tax_code varchar(50) NOT NULL CHECK (btrim(tax_code) <> ''),
    legal_name varchar(255) NOT NULL CHECK (btrim(legal_name) <> ''),
    taxpayer_type varchar(32) NOT NULL CHECK (taxpayer_type IN ('ENTERPRISE','HOUSEHOLD_BUSINESS','OTHER')),
    calculation_method varchar(32) NOT NULL CHECK (calculation_method IN ('CREDIT_METHOD','DIRECT_METHOD')),
    direct_tax_basis varchar(32) CHECK (direct_tax_basis IN ('TURNOVER','VALUE_ADDED')),
    vat_registered boolean NOT NULL,
    rounding_policy varchar(32) NOT NULL CHECK (rounding_policy IN ('PER_LINE','PER_TAX_GROUP','WHOLE_DOCUMENT')),
    vat_price_policy varchar(32) NOT NULL CHECK (vat_price_policy IN ('INCLUSIVE','EXCLUSIVE')),
    effective_from timestamptz(6) NOT NULL,
    effective_to timestamptz(6),
    approval_status varchar(32) NOT NULL CHECK (approval_status IN ('DRAFT','APPROVED','INACTIVE')),
    approved_by varchar(255), approved_at timestamptz(6), approval_evidence text,
    supersedes_version_id varchar(64),
    changed_by varchar(255) NOT NULL CHECK (btrim(changed_by) <> ''),
    change_reason varchar(1000) NOT NULL CHECK (btrim(change_reason) <> ''),
    created_at timestamptz(6) NOT NULL,
    UNIQUE (merchant_id,version_number), UNIQUE (profile_version_id,merchant_id),
    FOREIGN KEY (supersedes_version_id,merchant_id)
        REFERENCES accounting_schema.taxpayer_profile_versions(profile_version_id,merchant_id),
    CHECK (effective_to IS NULL OR effective_to >= effective_from),
    CHECK ((calculation_method='CREDIT_METHOD' AND taxpayer_type='ENTERPRISE' AND direct_tax_basis IS NULL AND vat_registered)
        OR (calculation_method='DIRECT_METHOD' AND direct_tax_basis IS NOT NULL)),
    CHECK (taxpayer_type <> 'HOUSEHOLD_BUSINESS' OR (calculation_method='DIRECT_METHOD' AND direct_tax_basis='TURNOVER')),
    CHECK (approval_status <> 'APPROVED' OR (approved_at IS NOT NULL AND btrim(approved_by) <> '' AND approved_by IS NOT NULL
        AND approval_evidence IS NOT NULL AND btrim(approval_evidence) <> '')),
    EXCLUDE USING gist (merchant_id WITH =, tstzrange(effective_from,effective_to,'[]') WITH &&)
        WHERE (approval_status='APPROVED')
);
CREATE INDEX idx_taxpayer_versions_history ON accounting_schema.taxpayer_profile_versions(merchant_id,created_at DESC,profile_version_id);

CREATE TABLE accounting_schema.turnover_tax_rule_versions (
    rule_version_id varchar(64) PRIMARY KEY,
    merchant_id varchar(50) NOT NULL,
    profile_version_id varchar(64) NOT NULL,
    activity_code varchar(64) NOT NULL CHECK (btrim(activity_code) <> ''),
    component varchar(32) NOT NULL CHECK (component IN ('VAT','PERSONAL_INCOME_TAX')),
    applicable boolean NOT NULL,
    tax_base_policy varchar(32) NOT NULL,
    rate numeric(12,8),
    currency_code varchar(3) NOT NULL CHECK (currency_code ~ '^[A-Z]{3}$'),
    rounding_scale integer NOT NULL CHECK (rounding_scale BETWEEN 0 AND 4),
    rounding_mode varchar(32) NOT NULL CHECK (rounding_mode IN ('UP','DOWN','CEILING','FLOOR','HALF_UP','HALF_DOWN','HALF_EVEN','UNNECESSARY')),
    effective_from timestamptz(6) NOT NULL, effective_to timestamptz(6),
    approval_status varchar(32) NOT NULL CHECK (approval_status IN ('DRAFT','APPROVED','INACTIVE')),
    approved_by varchar(255), approved_at timestamptz(6),
    legal_reference text NOT NULL CHECK (btrim(legal_reference) <> ''),
    approval_evidence text NOT NULL CHECK (btrim(approval_evidence) <> ''),
    FOREIGN KEY (profile_version_id,merchant_id)
        REFERENCES accounting_schema.taxpayer_profile_versions(profile_version_id,merchant_id),
    CHECK (effective_to IS NULL OR effective_to >= effective_from),
    CHECK ((applicable AND tax_base_policy='FULL_GROSS' AND rate IS NOT NULL AND rate>0 AND rate<=1)
        OR (NOT applicable AND tax_base_policy='NOT_APPLICABLE' AND rate IS NULL)),
    CHECK (approval_status <> 'APPROVED' OR (approved_at IS NOT NULL AND approved_by IS NOT NULL AND btrim(approved_by) <> '')),
    EXCLUDE USING gist (merchant_id WITH =, profile_version_id WITH =, activity_code WITH =,
        component WITH =, tstzrange(effective_from,effective_to,'[]') WITH &&) WHERE (approval_status='APPROVED')
);

CREATE FUNCTION accounting_schema.reject_tax_evidence_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Tax evidence is append-only: % is prohibited', TG_OP;
END;
$$;
CREATE TRIGGER immutable_taxpayer_versions BEFORE UPDATE OR DELETE OR TRUNCATE ON accounting_schema.taxpayer_profile_versions
    FOR EACH STATEMENT EXECUTE FUNCTION accounting_schema.reject_tax_evidence_mutation();
CREATE TRIGGER immutable_turnover_rules BEFORE UPDATE OR DELETE OR TRUNCATE ON accounting_schema.turnover_tax_rule_versions
    FOR EACH STATEMENT EXECUTE FUNCTION accounting_schema.reject_tax_evidence_mutation();

-- Scoped additive RBAC. Roles grant access to drafts/read/scenario calculations, not legal approval.
INSERT INTO authorization_schema.permissions(permission_id,code,resource,action,description,service_code,status,created_at,updated_at)
SELECT 'contract-'||lower(code),code,'TAX',action,description,'POSADVANCE','ACTIVE',now(),now()
FROM (VALUES ('TAX_READ','READ','Read Merchant tax profiles'),('TAX_CREATE','CREATE','Create tax drafts'),
    ('TAX_UPDATE','UPDATE','Append tax draft revisions'),('TAX_REPORT','REPORT','Calculate approved tax scenarios')) AS p(code,action,description)
ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.business_roles(role_id,code,name,description,is_system_role,merchant_id,role_scope,status,created_at,updated_at,created_by,version,system_assignable)
VALUES ('system-tax-manager','TAX_MANAGER','Tax Manager','Manage tax drafts; no legal approval grant',true,NULL,'SYSTEM','ACTIVE',now(),now(),'TAX_MIGRATION',0,true),
       ('system-tax-reporter','TAX_REPORTER','Tax Reporter','Read tax profiles and calculate approved scenarios',true,NULL,'SYSTEM','ACTIVE',now(),now(),'TAX_MIGRATION',0,true);
INSERT INTO authorization_schema.role_permissions(permission_id,role_id,created_at,created_by,active)
SELECT p.permission_id,r.role_id,now(),'TAX_MIGRATION',true
FROM authorization_schema.permissions p CROSS JOIN authorization_schema.business_roles r
WHERE (r.role_id='system-tax-manager' AND p.code IN ('TAX_READ','TAX_CREATE','TAX_UPDATE','TAX_REPORT'))
   OR (r.role_id='system-tax-reporter' AND p.code IN ('TAX_READ','TAX_REPORT'));
-- No membership assignments, legal rate seeds, taxpayer backfill or automatic approval.
