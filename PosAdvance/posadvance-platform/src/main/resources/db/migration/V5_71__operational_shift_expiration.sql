-- CP-01A / DEC-ORD-21: Thời hạn vận hành (authorized_until), audit gia hạn bất biến và chính sách quyền quản lý/miễn ca.
-- Forward-only migration: giữ nguyên V5.70, giữ authorized_until NULL cho các ca lịch sử đã tồn tại.

ALTER TABLE finance_schema.operational_shift
    ADD COLUMN authorized_until timestamptz,
    ADD COLUMN open_request_id varchar(128);

ALTER TABLE finance_schema.operational_shift
    ADD CONSTRAINT ck_operational_shift_deadline
        CHECK (authorized_until IS NULL OR authorized_until > opened_at);

CREATE UNIQUE INDEX uq_operational_shift_open_idemp
    ON finance_schema.operational_shift (merchant_id, store_id, open_request_id)
    WHERE open_request_id IS NOT NULL;

CREATE INDEX idx_operational_shift_backlog
    ON finance_schema.operational_shift (merchant_id, store_id, status, authorized_until)
    WHERE status IN ('OPEN', 'CLOSING');

CREATE TABLE finance_schema.operational_shift_extension_audit (
    id uuid PRIMARY KEY,
    shift_id uuid NOT NULL REFERENCES finance_schema.operational_shift(id),
    merchant_id varchar(255) NOT NULL,
    store_id varchar(255) NOT NULL,
    membership_id varchar(255) NOT NULL,
    membership_domain varchar(32) NOT NULL,
    staff_subject_id varchar(255) NOT NULL,
    extended_by_subject varchar(255) NOT NULL,
    extended_by_membership_id varchar(255) NOT NULL,
    previous_authorized_until timestamptz,
    new_authorized_until timestamptz NOT NULL,
    reason varchar(1000) NOT NULL CHECK (btrim(reason) <> ''),
    previous_version bigint NOT NULL,
    new_version bigint NOT NULL,
    idempotency_key varchar(128),
    extended_at timestamptz NOT NULL DEFAULT clock_timestamp()
);

CREATE UNIQUE INDEX uq_operational_shift_ext_idemp
    ON finance_schema.operational_shift_extension_audit (shift_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

CREATE INDEX idx_operational_shift_ext_shift
    ON finance_schema.operational_shift_extension_audit (shift_id, extended_at DESC, id);

CREATE OR REPLACE FUNCTION finance_schema.protect_operational_shift_ext_audit()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Operational shift extension audit is immutable';
END;
$$;

CREATE TRIGGER trg_protect_operational_shift_ext_audit
    BEFORE UPDATE OR DELETE ON finance_schema.operational_shift_extension_audit
    FOR EACH ROW
    EXECUTE FUNCTION finance_schema.protect_operational_shift_ext_audit();

-- Bảo đảm catalog có đủ quyền quản lý ca, kiểm tiền và miễn ca; chỉ gán mặc định cho role hệ thống cấp quản lý/chủ.
INSERT INTO authorization_schema.permissions
    (permission_id, code, resource, action, service_code, status, permission_scope, description, created_at, updated_at)
VALUES
    ('contract-cash_shift_management', 'CASH_SHIFT_MANAGEMENT', 'CASH_SHIFT', 'MANAGEMENT',
     'POSADVANCE', 'ACTIVE', 'STORE', 'Mở, gia hạn và bắt đầu kết ca vận hành', now(), now()),
    ('contract-cash_shift_reconciliation', 'CASH_SHIFT_RECONCILIATION', 'CASH_SHIFT', 'RECONCILIATION',
     'POSADVANCE', 'ACTIVE', 'STORE', 'Đối chiếu, kiểm tiền và xác nhận đóng ca', now(), now()),
    ('contract-operational-shift-exempt', 'OPERATIONAL_SHIFT_EXEMPT', 'STORE', 'OPERATIONAL_SHIFT_EXEMPT',
     'POSADVANCE', 'ACTIVE', 'STORE', 'Miễn phiên vận hành cá nhân', now(), now())
ON CONFLICT (code) DO UPDATE
SET permission_scope = COALESCE(authorization_schema.permissions.permission_scope, 'STORE'),
    status = 'ACTIVE',
    updated_at = now();

INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_by, created_at)
SELECT
    'cp01a-' || r.code || '-' || p.code,
    r.role_id,
    p.permission_id,
    true,
    'V5_71__operational_shift_expiration',
    now()
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.code IN ('CASH_SHIFT_MANAGEMENT', 'CASH_SHIFT_RECONCILIATION', 'OPERATIONAL_SHIFT_EXEMPT')
WHERE r.merchant_id IS NULL
  AND r.owner_id IS NULL
  AND (r.is_system_role = true OR r.owner_scope = 'SYSTEM')
  AND r.code IN ('GROUP_OWNER', 'V2_MERCHANT_OWNER', 'STORE_MANAGER')
ON CONFLICT (role_id, permission_id) DO NOTHING;
