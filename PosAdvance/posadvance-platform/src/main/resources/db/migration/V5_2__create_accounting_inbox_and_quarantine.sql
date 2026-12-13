-- ============================================================================
-- V5_2__create_accounting_inbox_and_quarantine.sql
-- Accounting Module V1.3: Reliable Event Infrastructure (Phase C1)
-- Tables:
--   1. accounting_schema.accounting_inbox_events
--   2. accounting_schema.accounting_quarantine_events
--   3. accounting_schema.accounting_inbox_journal_references
-- ============================================================================

-- 1. Bảng lưu trữ sự kiện tiếp nhận (Accounting Inbox)
CREATE TABLE IF NOT EXISTS accounting_schema.accounting_inbox_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id VARCHAR(100) NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    schema_version VARCHAR(20) NOT NULL DEFAULT '1.0',
    source_service VARCHAR(100) NOT NULL,
    aggregate_type VARCHAR(100) NOT NULL,
    aggregate_id VARCHAR(100) NOT NULL,
    aggregate_version BIGINT,
    merchant_id VARCHAR(50) NOT NULL,
    store_id VARCHAR(50),
    correlation_id VARCHAR(100),
    causation_id VARCHAR(100),
    payload_hash VARCHAR(64) NOT NULL,
    raw_payload JSONB NOT NULL,
    topic VARCHAR(255) NOT NULL,
    kafka_partition INT NOT NULL DEFAULT 0,
    kafka_offset BIGINT NOT NULL DEFAULT 0,
    status VARCHAR(50) NOT NULL DEFAULT 'RECEIVED',
    error_category VARCHAR(100),
    last_error_message TEXT,
    retry_count INT NOT NULL DEFAULT 0,
    max_retries INT NOT NULL DEFAULT 3,
    lease_until TIMESTAMPTZ,
    received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_inbox_event_id UNIQUE (event_id),
    CONSTRAINT chk_inbox_status CHECK (status IN ('RECEIVED', 'PROCESSING', 'PROCESSED', 'FAILED', 'PERMANENTLY_FAILED', 'SKIPPED'))
);

CREATE INDEX IF NOT EXISTS idx_inbox_merchant_status ON accounting_schema.accounting_inbox_events (merchant_id, status);
CREATE INDEX IF NOT EXISTS idx_inbox_status_lease ON accounting_schema.accounting_inbox_events (status, lease_until);
CREATE INDEX IF NOT EXISTS idx_inbox_aggregate ON accounting_schema.accounting_inbox_events (aggregate_type, aggregate_id);
CREATE INDEX IF NOT EXISTS idx_inbox_created_at ON accounting_schema.accounting_inbox_events (created_at);

-- 2. Bảng cách ly thông điệp lỗi độc hại (Accounting Quarantine)
CREATE TABLE IF NOT EXISTS accounting_schema.accounting_quarantine_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    quarantine_key VARCHAR(255) NOT NULL,
    topic VARCHAR(255) NOT NULL,
    kafka_partition INT NOT NULL,
    kafka_offset BIGINT NOT NULL,
    raw_message TEXT NOT NULL,
    reason VARCHAR(100) NOT NULL,
    error_details TEXT,
    merchant_id VARCHAR(50),
    quarantined_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    redrive_status VARCHAR(50) NOT NULL DEFAULT 'QUARANTINED',
    resolved_at TIMESTAMPTZ,
    resolved_by VARCHAR(100),
    CONSTRAINT uq_quarantine_key UNIQUE (quarantine_key),
    CONSTRAINT chk_quarantine_redrive CHECK (redrive_status IN ('QUARANTINED', 'RESOLVED', 'DISCARDED'))
);

CREATE INDEX IF NOT EXISTS idx_quarantine_status ON accounting_schema.accounting_quarantine_events (redrive_status, quarantined_at);
CREATE INDEX IF NOT EXISTS idx_quarantine_merchant ON accounting_schema.accounting_quarantine_events (merchant_id);

-- 3. Bảng liên kết Inbox và Bút toán kế toán (Quan hệ 1-N: 1 sự kiện có thể sinh 0, 1 hoặc nhiều bút toán)
CREATE TABLE IF NOT EXISTS accounting_schema.accounting_inbox_journal_references (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    inbox_event_id UUID NOT NULL,
    journal_entry_id UUID NOT NULL,
    posting_purpose VARCHAR(100) NOT NULL DEFAULT 'PRIMARY',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_inbox_ref_inbox FOREIGN KEY (inbox_event_id) REFERENCES accounting_schema.accounting_inbox_events(id) ON DELETE CASCADE,
    CONSTRAINT fk_inbox_ref_journal FOREIGN KEY (journal_entry_id) REFERENCES accounting_schema.journal_entries(id) ON DELETE RESTRICT,
    CONSTRAINT uq_inbox_journal_ref UNIQUE (inbox_event_id, journal_entry_id)
);

CREATE INDEX IF NOT EXISTS idx_inbox_ref_journal ON accounting_schema.accounting_inbox_journal_references (journal_entry_id);

