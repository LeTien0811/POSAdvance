CREATE TABLE finance_schema.operational_shift (
    id uuid PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    store_id varchar(255) NOT NULL,
    membership_id varchar(255) NOT NULL,
    membership_domain varchar(32) NOT NULL,
    working_id varchar(255) NOT NULL,
    subject_id varchar(255) NOT NULL,
    status varchar(16) NOT NULL CHECK (status IN ('OPEN', 'CLOSING', 'CLOSED')),
    opened_by varchar(255) NOT NULL,
    opened_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    closing_by varchar(255),
    closing_at timestamptz,
    closed_by varchar(255),
    closed_at timestamptz,
    cash_shift_id uuid UNIQUE REFERENCES finance_schema.cash_shifts(id),
    version bigint NOT NULL DEFAULT 0,
    CHECK ((status = 'OPEN') = (closing_at IS NULL)),
    CHECK ((status = 'CLOSED') = (closed_at IS NOT NULL))
);
CREATE UNIQUE INDEX uq_operational_shift_active
    ON finance_schema.operational_shift (merchant_id, store_id, membership_id, membership_domain)
    WHERE status IN ('OPEN', 'CLOSING');
CREATE INDEX idx_operational_shift_history
    ON finance_schema.operational_shift (merchant_id, store_id, opened_at DESC, id);

INSERT INTO authorization_schema.permissions
 (permission_id, code, resource, action, service_code, status, permission_scope, description, created_at, updated_at)
VALUES ('contract-operational-shift-exempt', 'OPERATIONAL_SHIFT_EXEMPT', 'STORE',
 'OPERATIONAL_SHIFT_EXEMPT', 'POSADVANCE', 'ACTIVE', 'STORE', 'Miễn phiên vận hành cá nhân', now(), now()),
 ('contract-pos_operation', 'POS_OPERATION', 'ORDER', 'POS_OPERATION',
  'ORDER_SERVICE', 'ACTIVE', 'STORE', 'Thao tác bán hàng tại quầy POS', now(), now()),
 ('contract-price_catalog', 'PRICE_CATALOG', 'PRICE', 'CATALOG',
  'CATALOG_SERVICE', 'ACTIVE', 'MERCHANT', 'Xem bảng giá bán', now(), now())
ON CONFLICT (code) DO NOTHING;
