-- Dot 6 6A-4a: gio FROZEN giu ton (inventory hold) + claim khuyen mai
-- theo frozen_order_id trong TTL 15 phut. Additive, khong backfill:
-- gio PREPARED cu giu nguyen duong prepare/consume lich su.
ALTER TABLE order_schema.carts
    ADD COLUMN IF NOT EXISTS reservation_id uuid,
    ADD COLUMN IF NOT EXISTS frozen_order_id uuid,
    ADD COLUMN IF NOT EXISTS frozen_expires_at timestamptz;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'ck_carts_frozen_state'
          AND conrelid = 'order_schema.carts'::regclass
    ) THEN
        ALTER TABLE order_schema.carts
            ADD CONSTRAINT ck_carts_frozen_state CHECK (
                status <> 'FROZEN'
                OR (preparation_id IS NOT NULL
                    AND frozen_order_id IS NOT NULL
                    AND frozen_expires_at IS NOT NULL)
            );
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_v5151_carts_frozen_due
    ON order_schema.carts (frozen_expires_at, id)
    WHERE status = 'FROZEN';

DO $$
DECLARE
    n_prepared bigint;
BEGIN
    SELECT count(*) INTO n_prepared
    FROM order_schema.carts WHERE status = 'PREPARED';
    RAISE NOTICE 'V5_151 cart frozen columns added; legacy PREPARED carts=%', n_prepared;
END $$;
