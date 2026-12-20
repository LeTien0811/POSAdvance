ALTER TABLE product_schema.merchant_product_assignment
    ADD COLUMN inventory_tracking_mode varchar(24),
    ADD COLUMN picking_policy varchar(16),
    ADD CONSTRAINT ck_mpa_explicit_lot_tracking CHECK (
        (inventory_tracking_mode IS NULL AND picking_policy IS NULL)
        OR (inventory_tracking_mode IS NOT NULL AND inventory_tracking_mode = 'LOT_TRACKED'
            AND picking_policy IS NOT NULL AND picking_policy IN ('FEFO','FIFO')
            AND track_inventory IS TRUE)
    );
