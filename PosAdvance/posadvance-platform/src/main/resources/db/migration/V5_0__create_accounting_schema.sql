-- ==============================================================================
-- FINPOS ACCOUNTING FOUNDATION — V5.0 CREATE ACCOUNTING SCHEMA
-- ==============================================================================
-- Module: Accounting Foundation V1.2
-- Database: PostgreSQL 15+
-- Standards: Thông tư 99/2025/TT-BTC & Multi-Tenant Sacred Invariants
-- Triggers: Immutability on POSTED, Line Sum Verification, Period Lock Check
-- ==============================================================================

CREATE SCHEMA IF NOT EXISTS accounting_schema;

-- ------------------------------------------------------------------------------
-- 1. ACCOUNTING CONFIGURATION (Single Source of Truth per Merchant)
-- ------------------------------------------------------------------------------
CREATE TABLE accounting_schema.accounting_configs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    merchant_id VARCHAR(50) NOT NULL UNIQUE,
    accounting_regime VARCHAR(50) NOT NULL DEFAULT 'CIRCULAR_99',
    vat_calculation_method VARCHAR(50) NOT NULL DEFAULT 'UNCONFIGURED',
    fiscal_year_start_month INT NOT NULL DEFAULT 1 CHECK (fiscal_year_start_month BETWEEN 1 AND 12),
    currency_code VARCHAR(10) NOT NULL DEFAULT 'VND',
    auto_post_standard_journals BOOLEAN NOT NULL DEFAULT false,
    is_active BOOLEAN NOT NULL DEFAULT true,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_acc_regime CHECK (accounting_regime IN ('CIRCULAR_99', 'CIRCULAR_133')),
    CONSTRAINT chk_vat_method CHECK (vat_calculation_method IN ('UNCONFIGURED', 'DEDUCTION', 'DIRECT_PERCENTAGE', 'DIRECT_VALUE_ADDED'))
);

-- ------------------------------------------------------------------------------
-- 2. CHART OF ACCOUNTS (Hệ thống Tài khoản)
-- ------------------------------------------------------------------------------
CREATE TABLE accounting_schema.chart_of_accounts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    merchant_id VARCHAR(50), -- NULL if system standard template
    code VARCHAR(50) NOT NULL,
    name VARCHAR(255) NOT NULL,
    regime VARCHAR(50) NOT NULL DEFAULT 'CIRCULAR_99',
    is_system_standard BOOLEAN NOT NULL DEFAULT false,
    is_active BOOLEAN NOT NULL DEFAULT true,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_coa_code UNIQUE NULLS NOT DISTINCT (merchant_id, code)
);

-- ------------------------------------------------------------------------------
-- 3. ACCOUNTS (Tài khoản Kế toán Chi tiết)
-- ------------------------------------------------------------------------------
CREATE TABLE accounting_schema.accounts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    chart_of_accounts_id UUID NOT NULL REFERENCES accounting_schema.chart_of_accounts(id),
    merchant_id VARCHAR(50), -- NULL if system template; populated for tenant accounts
    code VARCHAR(50) NOT NULL,
    name VARCHAR(255) NOT NULL,
    category VARCHAR(50) NOT NULL, -- ASSET, LIABILITY, EQUITY, REVENUE, EXPENSE, OFF_BALANCE
    nature VARCHAR(50) NOT NULL,   -- DEBIT, CREDIT, DUAL
    parent_code VARCHAR(50),
    account_level INT NOT NULL DEFAULT 1 CHECK (account_level BETWEEN 1 AND 5),
    is_postable BOOLEAN NOT NULL DEFAULT true,
    is_active BOOLEAN NOT NULL DEFAULT true,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_account_code_per_coa UNIQUE (chart_of_accounts_id, code),
    CONSTRAINT uq_accounts_composite UNIQUE NULLS NOT DISTINCT (merchant_id, id),
    CONSTRAINT chk_account_category CHECK (category IN ('ASSET', 'LIABILITY', 'EQUITY', 'REVENUE', 'EXPENSE', 'OFF_BALANCE')),
    CONSTRAINT chk_account_nature CHECK (nature IN ('DEBIT', 'CREDIT', 'DUAL'))
);

-- ------------------------------------------------------------------------------
-- 4. FISCAL YEARS (Năm Tài chính)
-- ------------------------------------------------------------------------------
CREATE TABLE accounting_schema.fiscal_years (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    merchant_id VARCHAR(50) NOT NULL,
    year_number INT NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    is_closed BOOLEAN NOT NULL DEFAULT false,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_fiscal_year UNIQUE (merchant_id, year_number),
    CONSTRAINT uq_fiscal_year_composite UNIQUE (merchant_id, id),
    CONSTRAINT chk_fiscal_year_dates CHECK (end_date >= start_date)
);

-- ------------------------------------------------------------------------------
-- 5. ACCOUNTING PERIODS (Kỳ Kế toán — Hỗ trợ storeId NULL qua UNIQUE NULLS NOT DISTINCT)
-- ------------------------------------------------------------------------------
CREATE TABLE accounting_schema.accounting_periods (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    merchant_id VARCHAR(50) NOT NULL,
    store_id VARCHAR(50), -- NULL if enterprise-wide period
    fiscal_year_id UUID NOT NULL,
    period_number INT NOT NULL CHECK (period_number BETWEEN 1 AND 16),
    period_code VARCHAR(50) NOT NULL, -- e.g. '2026-07'
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    is_closed BOOLEAN NOT NULL DEFAULT false,
    lock_status VARCHAR(50) NOT NULL DEFAULT 'OPEN',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_period_code UNIQUE NULLS NOT DISTINCT (merchant_id, store_id, period_code),
    CONSTRAINT uq_period_composite UNIQUE (merchant_id, id),
    CONSTRAINT fk_period_fiscal_year FOREIGN KEY (merchant_id, fiscal_year_id) REFERENCES accounting_schema.fiscal_years(merchant_id, id),
    CONSTRAINT chk_period_dates CHECK (end_date >= start_date),
    CONSTRAINT chk_period_lock_status CHECK (lock_status IN ('OPEN', 'SOFT_LOCKED', 'HARD_LOCKED'))
);

-- ------------------------------------------------------------------------------
-- 6. JOURNAL ENTRIES (Bút toán Sổ cái Chung)
-- ------------------------------------------------------------------------------
CREATE TABLE accounting_schema.journal_entries (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    merchant_id VARCHAR(50) NOT NULL,
    store_id VARCHAR(50),
    entry_number VARCHAR(100) NOT NULL,
    entry_type VARCHAR(50) NOT NULL DEFAULT 'STANDARD',
    status VARCHAR(50) NOT NULL DEFAULT 'DRAFT',
    entry_date DATE NOT NULL,
    posting_date DATE NOT NULL,
    fiscal_year_id UUID NOT NULL,
    accounting_period_id UUID NOT NULL,
    total_debit NUMERIC(19, 4) NOT NULL DEFAULT 0.0000,
    total_credit NUMERIC(19, 4) NOT NULL DEFAULT 0.0000,
    currency_code VARCHAR(10) NOT NULL DEFAULT 'VND',
    business_posting_key VARCHAR(150),
    source_module VARCHAR(50),
    source_document_type VARCHAR(50),
    source_document_id VARCHAR(100),
    source_event_id VARCHAR(100),
    correlation_id VARCHAR(100),
    description TEXT,
    reversed_by_entry_id UUID REFERENCES accounting_schema.journal_entries(id),
    posted_at TIMESTAMP WITH TIME ZONE,
    posted_by VARCHAR(100),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by VARCHAR(100),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    CONSTRAINT uq_journal_entry_number UNIQUE (merchant_id, entry_number),
    CONSTRAINT uq_journal_business_key UNIQUE (merchant_id, business_posting_key),
    CONSTRAINT uq_journal_composite UNIQUE (merchant_id, id),
    CONSTRAINT chk_journal_balanced CHECK (total_debit = total_credit AND total_debit >= 0),
    CONSTRAINT chk_journal_entry_type CHECK (entry_type IN ('STANDARD', 'REVERSAL', 'ADJUSTMENT', 'CLOSING')),
    CONSTRAINT chk_journal_status CHECK (status IN ('DRAFT', 'VALIDATED', 'POSTED', 'REVERSED')),
    CONSTRAINT fk_journal_period FOREIGN KEY (merchant_id, accounting_period_id) REFERENCES accounting_schema.accounting_periods(merchant_id, id),
    CONSTRAINT fk_journal_fiscal_year FOREIGN KEY (merchant_id, fiscal_year_id) REFERENCES accounting_schema.fiscal_years(merchant_id, id)
);

-- ------------------------------------------------------------------------------
-- 7. JOURNAL LINES (Dòng Bút toán Chi tiết)
-- ------------------------------------------------------------------------------
CREATE TABLE accounting_schema.journal_lines (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    journal_entry_id UUID NOT NULL,
    merchant_id VARCHAR(50) NOT NULL,
    line_number INT NOT NULL,
    account_id UUID NOT NULL,
    debit_amount NUMERIC(19, 4) NOT NULL DEFAULT 0.0000,
    credit_amount NUMERIC(19, 4) NOT NULL DEFAULT 0.0000,
    currency_code VARCHAR(10) NOT NULL DEFAULT 'VND',
    description VARCHAR(500),
    partner_id VARCHAR(100),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_journal_line_number UNIQUE (journal_entry_id, line_number),
    CONSTRAINT fk_journal_line_entry FOREIGN KEY (merchant_id, journal_entry_id) REFERENCES accounting_schema.journal_entries(merchant_id, id),
    CONSTRAINT fk_journal_line_account FOREIGN KEY (merchant_id, account_id) REFERENCES accounting_schema.accounts(merchant_id, id),
    CONSTRAINT chk_line_amounts_non_negative CHECK (debit_amount >= 0 AND credit_amount >= 0),
    CONSTRAINT chk_line_single_sided CHECK (NOT (debit_amount > 0 AND credit_amount > 0)),
    CONSTRAINT chk_line_not_zero CHECK (NOT (debit_amount = 0 AND credit_amount = 0))
);

-- ------------------------------------------------------------------------------
-- 8. ACCOUNTING AUDITS (Vết Kiểm toán Miền Kế toán)
-- ------------------------------------------------------------------------------
CREATE TABLE accounting_schema.accounting_audits (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    merchant_id VARCHAR(50) NOT NULL,
    entity_type VARCHAR(50) NOT NULL,
    entity_id VARCHAR(100) NOT NULL,
    action VARCHAR(50) NOT NULL,
    old_state JSONB,
    new_state JSONB,
    actor_id VARCHAR(100),
    actor_role VARCHAR(50),
    reason VARCHAR(500),
    timestamp TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- ==============================================================================
-- DATABASE TRIGGERS — THIẾT LẬP CÁC BẤT BIẾN KẾ TOÁN Ở CẤP CƠ SỞ DỮ LIỆU
-- ==============================================================================

-- ------------------------------------------------------------------------------
-- TRIGGER 1: Bảo vệ Bút toán POSTED & Kiểm soát Chuyển trạng thái
-- ------------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION accounting_schema.trg_fn_protect_posted_journal()
RETURNS TRIGGER AS $$
BEGIN
    IF TG_OP = 'UPDATE' THEN
        -- Nếu bản ghi cũ đã POSTED
        IF OLD.status = 'POSTED' THEN
            -- Trường hợp vẫn giữ POSTED: Cấm sửa đổi bất kỳ trường tài chính và định danh nào
            IF NEW.status = 'POSTED' THEN
                IF OLD.entry_number <> NEW.entry_number OR
                   OLD.entry_date <> NEW.entry_date OR
                   OLD.posting_date <> NEW.posting_date OR
                   OLD.total_debit <> NEW.total_debit OR
                   OLD.total_credit <> NEW.total_credit OR
                   OLD.business_posting_key IS DISTINCT FROM NEW.business_posting_key OR
                   OLD.merchant_id <> NEW.merchant_id OR
                   OLD.fiscal_year_id <> NEW.fiscal_year_id OR
                   OLD.accounting_period_id <> NEW.accounting_period_id OR
                   OLD.source_document_type IS DISTINCT FROM NEW.source_document_type OR
                   OLD.source_document_id IS DISTINCT FROM NEW.source_document_id THEN
                    RAISE EXCEPTION 'CANNOT_MODIFY_POSTED_JOURNAL: Entry % has immutable financial and metadata fields', OLD.entry_number;
                END IF;
            -- Trường hợp chuyển sang REVERSED: Được phép cập nhật nhưng vẫn cấm sửa tiền và các trường cốt lõi
            ELSIF NEW.status = 'REVERSED' THEN
                IF OLD.total_debit <> NEW.total_debit OR OLD.total_credit <> NEW.total_credit OR OLD.entry_number <> NEW.entry_number THEN
                    RAISE EXCEPTION 'CANNOT_MODIFY_POSTED_JOURNAL_FINANCIALS: Entry % amounts cannot be modified when reversing', OLD.entry_number;
                END IF;
            -- Chuyển về DRAFT hoặc VALIDATED từ POSTED là bất hợp pháp
            ELSE
                RAISE EXCEPTION 'ILLEGAL_STATE_TRANSITION: Cannot transition journal % from POSTED to %', OLD.entry_number, NEW.status;
            END IF;
        -- Nếu bản ghi cũ đã REVERSED: Cấm sửa vĩnh viễn
        ELSIF OLD.status = 'REVERSED' THEN
            RAISE EXCEPTION 'CANNOT_MODIFY_REVERSED_JOURNAL: Entry % is permanently reversed and cannot be modified', OLD.entry_number;
        -- Nếu bản ghi cũ là DRAFT hoặc VALIDATED: Chặn chuyển lùi hoặc nhảy cóc bất hợp pháp
        ELSIF OLD.status = 'DRAFT' AND NEW.status = 'REVERSED' THEN
            RAISE EXCEPTION 'ILLEGAL_STATE_TRANSITION: Cannot transition DRAFT journal directly to REVERSED';
        END IF;

        NEW.updated_at = CURRENT_TIMESTAMP;
        RETURN NEW;

    ELSIF TG_OP = 'DELETE' THEN
        -- Chặn xóa hoàn toàn đối với bút toán đã POSTED hoặc REVERSED
        IF OLD.status IN ('POSTED', 'REVERSED') THEN
            RAISE EXCEPTION 'CANNOT_DELETE_POSTED_JOURNAL: Entry % is immutable and cannot be deleted', OLD.entry_number;
        END IF;
        -- Sửa lỗi logic: BEFORE DELETE phải return OLD (không return NEW)
        RETURN OLD;
    END IF;

    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_journal_immutability
BEFORE UPDATE OR DELETE ON accounting_schema.journal_entries
FOR EACH ROW EXECUTE FUNCTION accounting_schema.trg_fn_protect_posted_journal();

-- ------------------------------------------------------------------------------
-- TRIGGER 2: Bảo vệ Journal Lines thuộc Bút toán Đã POSTED hoặc REVERSED
-- ------------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION accounting_schema.trg_fn_protect_posted_journal_lines()
RETURNS TRIGGER AS $$
DECLARE
    v_journal_status VARCHAR(50);
    v_journal_number VARCHAR(100);
BEGIN
    IF TG_OP = 'INSERT' THEN
        SELECT status, entry_number INTO v_journal_status, v_journal_number
        FROM accounting_schema.journal_entries
        WHERE id = NEW.journal_entry_id;

        IF v_journal_status IN ('POSTED', 'REVERSED') THEN
            RAISE EXCEPTION 'CANNOT_ADD_LINE_TO_POSTED_JOURNAL: Entry % is already % and cannot receive new lines', v_journal_number, v_journal_status;
        END IF;
        RETURN NEW;

    ELSIF TG_OP = 'UPDATE' THEN
        SELECT status, entry_number INTO v_journal_status, v_journal_number
        FROM accounting_schema.journal_entries
        WHERE id = OLD.journal_entry_id;

        IF v_journal_status IN ('POSTED', 'REVERSED') THEN
            RAISE EXCEPTION 'CANNOT_MODIFY_LINE_OF_POSTED_JOURNAL: Lines of entry % (%) cannot be modified', v_journal_number, v_journal_status;
        END IF;
        RETURN NEW;

    ELSIF TG_OP = 'DELETE' THEN
        SELECT status, entry_number INTO v_journal_status, v_journal_number
        FROM accounting_schema.journal_entries
        WHERE id = OLD.journal_entry_id;

        IF v_journal_status IN ('POSTED', 'REVERSED') THEN
            RAISE EXCEPTION 'CANNOT_DELETE_LINE_OF_POSTED_JOURNAL: Lines of entry % (%) cannot be deleted', v_journal_number, v_journal_status;
        END IF;
        RETURN OLD;
    END IF;

    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_journal_line_immutability
BEFORE INSERT OR UPDATE OR DELETE ON accounting_schema.journal_lines
FOR EACH ROW EXECUTE FUNCTION accounting_schema.trg_fn_protect_posted_journal_lines();

-- ------------------------------------------------------------------------------
-- TRIGGER 3: Kiểm tra Cân đối Tổng Lines vs Header & Tối thiểu 2 Dòng khi Posting
-- ------------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION accounting_schema.trg_fn_verify_journal_balance_at_post()
RETURNS TRIGGER AS $$
DECLARE
    v_line_count INT;
    v_sum_debit NUMERIC(19, 4);
    v_sum_credit NUMERIC(19, 4);
    v_debit_lines INT;
    v_credit_lines INT;
BEGIN
    -- Chỉ kiểm tra khi trạng thái được chuyển sang POSTED
    IF NEW.status = 'POSTED' AND (TG_OP = 'INSERT' OR OLD.status <> 'POSTED') THEN
        SELECT 
            COUNT(*),
            COALESCE(SUM(debit_amount), 0),
            COALESCE(SUM(credit_amount), 0),
            COUNT(CASE WHEN debit_amount > 0 THEN 1 END),
            COUNT(CASE WHEN credit_amount > 0 THEN 1 END)
        INTO 
            v_line_count,
            v_sum_debit,
            v_sum_credit,
            v_debit_lines,
            v_credit_lines
        FROM accounting_schema.journal_lines
        WHERE journal_entry_id = NEW.id;

        IF v_line_count < 2 THEN
            RAISE EXCEPTION 'INVALID_JOURNAL_LINES: Entry % must have at least 2 lines (found %)', NEW.entry_number, v_line_count;
        END IF;

        IF v_debit_lines < 1 OR v_credit_lines < 1 THEN
            RAISE EXCEPTION 'INVALID_JOURNAL_LINES: Entry % must have at least one debit line and one credit line', NEW.entry_number;
        END IF;

        IF v_sum_debit <> NEW.total_debit OR v_sum_credit <> NEW.total_credit OR v_sum_debit <> v_sum_credit THEN
            RAISE EXCEPTION 'UNBALANCED_JOURNAL_LINES: Entry % line sums (Debit: %, Credit: %) do not match header (Debit: %, Credit: %)', 
                NEW.entry_number, v_sum_debit, v_sum_credit, NEW.total_debit, NEW.total_credit;
        END IF;
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_journal_verify_balance_at_post
BEFORE INSERT OR UPDATE ON accounting_schema.journal_entries
FOR EACH ROW EXECUTE FUNCTION accounting_schema.trg_fn_verify_journal_balance_at_post();

-- ------------------------------------------------------------------------------
-- TRIGGER 4: Kiểm tra Khóa sổ Kỳ Kế toán khi Posting
-- ------------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION accounting_schema.trg_fn_check_period_lock_at_post()
RETURNS TRIGGER AS $$
DECLARE
    v_is_closed BOOLEAN;
    v_lock_status VARCHAR(50);
BEGIN
    IF NEW.status = 'POSTED' AND (TG_OP = 'INSERT' OR OLD.status <> 'POSTED') THEN
        SELECT is_closed, lock_status
        INTO v_is_closed, v_lock_status
        FROM accounting_schema.accounting_periods
        WHERE id = NEW.accounting_period_id AND merchant_id = NEW.merchant_id;

        IF NOT FOUND THEN
            RAISE EXCEPTION 'PERIOD_NOT_FOUND: Accounting period % not found for merchant %', NEW.accounting_period_id, NEW.merchant_id;
        END IF;

        IF v_is_closed = true OR v_lock_status <> 'OPEN' THEN
            RAISE EXCEPTION 'ACCOUNTING_PERIOD_CLOSED: Cannot post entry % to closed or locked period (lock_status: %)', 
                NEW.entry_number, v_lock_status;
        END IF;
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_journal_check_period_lock_at_post
BEFORE INSERT OR UPDATE ON accounting_schema.journal_entries
FOR EACH ROW EXECUTE FUNCTION accounting_schema.trg_fn_check_period_lock_at_post();

-- ------------------------------------------------------------------------------
-- 9. PERFORMANCE INDEXES
-- ------------------------------------------------------------------------------
CREATE INDEX idx_journal_entries_merchant_date ON accounting_schema.journal_entries(merchant_id, posting_date);
CREATE INDEX idx_journal_entries_status ON accounting_schema.journal_entries(merchant_id, status);
CREATE INDEX idx_journal_entries_period ON accounting_schema.journal_entries(accounting_period_id);
CREATE INDEX idx_journal_lines_account ON accounting_schema.journal_lines(account_id);
CREATE INDEX idx_journal_lines_entry ON accounting_schema.journal_lines(journal_entry_id);
