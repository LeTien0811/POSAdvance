-- Opaque download metadata only. Workbook/Word bytes use private temporary storage.
CREATE TABLE order_schema.assistant_tax_exports (
    code_hash varchar(64) PRIMARY KEY CHECK (code_hash ~ '^[0-9a-f]{64}$'),
    merchant_id varchar(128) NOT NULL,
    actor_subject varchar(255) NOT NULL,
    actor_issuer varchar(512) NOT NULL,
    membership_id varchar(128) NOT NULL,
    store_context_id varchar(128) NOT NULL,
    report_period varchar(7) NOT NULL CHECK (report_period ~ '^[0-9]{4}-([0-9]{2}|Q[1-4])$'),
    file_format varchar(4) NOT NULL CHECK (file_format IN ('DOCX','XLSX')),
    byte_size integer NOT NULL CHECK (byte_size > 0),
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL CHECK (expires_at > created_at)
);
CREATE INDEX idx_assistant_tax_exports_expiry ON order_schema.assistant_tax_exports (expires_at);
CREATE INDEX idx_assistant_tax_exports_actor ON order_schema.assistant_tax_exports
    (merchant_id, actor_subject, actor_issuer, membership_id, store_context_id, expires_at);
