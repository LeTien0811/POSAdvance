-- COGS snapshot bất biến trên nghĩa vụ ghi sổ; null = chưa đủ bằng chứng giá vốn.
ALTER TABLE accounting_schema.posting_obligations
    ADD COLUMN IF NOT EXISTS cogs_amount NUMERIC(19,4);
ALTER TABLE accounting_schema.posting_account_mappings
    ADD COLUMN IF NOT EXISTS cogs_account_code VARCHAR(32),
    ADD COLUMN IF NOT EXISTS inventory_account_code VARCHAR(32);
