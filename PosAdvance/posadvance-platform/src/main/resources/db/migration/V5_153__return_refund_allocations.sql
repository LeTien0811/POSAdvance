-- 6A-5b: phan bo hoan tien theo tung phan thanh toan goc.
-- Additive: bang moi trong order_schema; noi long original_payment_id cua
-- cash_refund_transactions vi don frozen/combined khong co payment_transactions
-- tien mat rieng (chung cu la order_payment_allocations + return_refund_allocations).
CREATE TABLE order_schema.return_refund_allocations (
    id uuid PRIMARY KEY,
    return_case_id uuid NOT NULL REFERENCES order_schema.return_cases(id),
    order_payment_allocation_id uuid REFERENCES order_schema.order_payment_allocations(id),
    sequence_no integer NOT NULL CHECK (sequence_no >= 1),
    original_method varchar(32) NOT NULL,
    refund_method varchar(32) NOT NULL
        CHECK (refund_method IN ('DEBT_ADJUSTMENT','CASH','MANUAL_BANK_TRANSFER')),
    amount numeric(19,4) NOT NULL CHECK (amount >= 0),
    status varchar(32) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING','PENDING_DISBURSEMENT','SETTLED')),
    money_account_id uuid,
    external_reference varchar(128),
    refund_transaction_id uuid,
    shift_id uuid,
    switch_reason text,
    switch_evidence_reference varchar(255),
    settled_by varchar(255),
    settled_at timestamp,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    version bigint,
    CONSTRAINT uk_return_refund_allocations_case_sequence
        UNIQUE (return_case_id, sequence_no)
);
CREATE INDEX idx_v5153_refund_allocation_case
    ON order_schema.return_refund_allocations (return_case_id);
CREATE INDEX idx_v5153_refund_allocation_original
    ON order_schema.return_refund_allocations (order_payment_allocation_id);

ALTER TABLE finance_schema.cash_refund_transactions
    ALTER COLUMN original_payment_id DROP NOT NULL;

DO $$
DECLARE legacy_cases bigint;
BEGIN
    SELECT count(*) INTO legacy_cases
    FROM order_schema.return_cases c
    WHERE c.approved_refund_amount > 0
      AND NOT EXISTS (SELECT 1 FROM order_schema.return_refund_allocations a
                      WHERE a.return_case_id = c.id);
    RAISE NOTICE 'V5_153 legacy approved return cases without refund allocations: %', legacy_cases;
END $$;
