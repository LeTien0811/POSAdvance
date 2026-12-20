ALTER TABLE product_schema.merchant_product_assignment
    ADD COLUMN turnover_activity_code varchar(64)
    CHECK (turnover_activity_code IS NULL OR turnover_activity_code='DISTRIBUTION_GOODS');
ALTER TABLE order_schema.orders ADD COLUMN direct_turnover_vat_amount numeric(19,4);
ALTER TABLE order_schema.order_items
    ADD COLUMN direct_turnover_base numeric(19,4),
    ADD COLUMN direct_turnover_vat_amount numeric(19,4),
    ADD COLUMN direct_turnover_evidence text,
    ADD CONSTRAINT ck_order_line_direct_turnover_evidence CHECK (
        (direct_turnover_base IS NULL AND direct_turnover_vat_amount IS NULL AND direct_turnover_evidence IS NULL)
        OR (direct_turnover_base IS NOT NULL AND direct_turnover_base >= 0 AND direct_turnover_vat_amount IS NOT NULL
            AND direct_turnover_vat_amount BETWEEN 0 AND direct_turnover_base AND direct_turnover_evidence IS NOT NULL));
ALTER TABLE order_schema.return_cases ADD COLUMN approved_direct_turnover_vat_amount numeric(19,4);
