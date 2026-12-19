-- V5_149: Dot 6 Order/POS/Inventory/Stock, 6A-1a — nen snapshot
-- don vi/VAT/thanh toan ket hop (additive, chua doi logic ban).
--
-- Nen: nhanh muse/order-pos-inventory-dot6 tao tu candidate
-- muse/candidate-dot3b-4-5 @ 5bad844 (migration max V5_148), Owner
-- duyet bao cao Giai doan 0 + 4 diem cong ra ngay 2026-12-20.
-- Dot 6 lay so tu V5_149; DOT (Codex) ne V5_160+ neu co migration
-- rieng. Commit nay IMPLEMENTED_UNVERIFIED, tests NOT_RUN phia Muse
-- (khong Java/Maven/PostgreSQL local), cho cong Owner.
--
-- Contract van ban: docs/order-pos-inventory-dot6/
-- 6A-1A_CONTRACT_SNAPSHOT.md. Tom tat binding:
--   * Snapshot don vi all-or-none: unit_code + conversion_rate
--     (>= 1, numeric(19,6)) + base_unit_code + base_quantity
--     (numeric(19,4)); dong lich su ca nhom NULL, khong backfill
--     suy dien, chi NOTICE so dong NULL tung bang.
--   * cart_lines.quantity = so luong theo unit_code ban (tu 6A-3);
--     inventory_hold_lines.quantity = so co so da giu (CHECK
--     base_quantity = quantity khi co snapshot);
--     inventory_movements.quantity_delta = delta co so co dau,
--     transaction_quantity cung dau; stock item quantity_* = so
--     giao dich (tu 6A-6), rieng stock_take 3 cot quantity hien huu
--     giu la so co so nen khong them base_quantity trung nghia.
--   * LotBalance on_hand_qty/reserved_qty nang numeric(15,4) ->
--     numeric(19,4) theo quyet dinh Owner, dong bo
--     InventoryBalance/InventoryMovement.
--   * VAT dong: contract that la VatClassificationApi (Product,
--     V5_142) noi TaxCalculationFacade (Accounting) o 6A-3; cot
--     snapshot phan loai moi tren order_items, vat_rate hien huu la
--     rateFraction. CHECK: ca nhom NULL (don cu) hoac TAXABLE +
--     rate_percent NOT NULL hoac EXEMPT/NOT_DECLARED + rate NULL.
--   * order_payment_allocations: thanh toan ket hop toi da 2
--     phuong thuc CASH/MANUAL_TRANSFER/DEBT, sequence_no 1..2,
--     unique (order_id, sequence_no); tong allocation = tong don
--     do 6A-4 cuong che trong transaction. Don cu khong co dong
--     allocation = mot phuong thuc theo orders.payment_method.
-- Khong DROP cot/bang cu, khong FK xuyen module moi (FK duy nhat
-- trong cung order_schema), BigDecimal numeric(19,4).

SET LOCAL lock_timeout = '5s';

LOCK TABLE order_schema.cart_lines,
           order_schema.orders,
           order_schema.order_items,
           catalog_schema.inventory_hold_lines,
           catalog_schema.inventory_movements,
           catalog_schema.stock_receipt_items,
           catalog_schema.stock_transfer_items,
           catalog_schema.stock_issue_items,
           catalog_schema.stock_take_adjustment_items,
           catalog_schema.lot_balances
IN SHARE ROW EXCLUSIVE MODE;

-- =====================================================================
-- 1. Cart line: snapshot don vi ban
-- =====================================================================
ALTER TABLE order_schema.cart_lines
    ADD COLUMN IF NOT EXISTS unit_code varchar(32),
    ADD COLUMN IF NOT EXISTS conversion_rate numeric(19, 6),
    ADD COLUMN IF NOT EXISTS base_unit_code varchar(32),
    ADD COLUMN IF NOT EXISTS base_quantity numeric(19, 4);

CREATE INDEX IF NOT EXISTS idx_v5149_cart_line_product_unit
    ON order_schema.cart_lines (cart_id, product_id, unit_code);

-- =====================================================================
-- 2. Hold line: don vi giao dich goc + so co so da giu
-- =====================================================================
ALTER TABLE catalog_schema.inventory_hold_lines
    ADD COLUMN IF NOT EXISTS unit_code varchar(32),
    ADD COLUMN IF NOT EXISTS transaction_quantity numeric(19, 4),
    ADD COLUMN IF NOT EXISTS conversion_rate numeric(19, 6),
    ADD COLUMN IF NOT EXISTS base_unit_code varchar(32),
    ADD COLUMN IF NOT EXISTS base_quantity numeric(19, 4);

-- =====================================================================
-- 3. Movement: don vi giao dich + lo (lot_id NULL = khong theo lo)
-- =====================================================================
ALTER TABLE catalog_schema.inventory_movements
    ADD COLUMN IF NOT EXISTS unit_code varchar(32),
    ADD COLUMN IF NOT EXISTS transaction_quantity numeric(19, 4),
    ADD COLUMN IF NOT EXISTS conversion_rate numeric(19, 6),
    ADD COLUMN IF NOT EXISTS base_unit_code varchar(32),
    ADD COLUMN IF NOT EXISTS lot_id varchar(255);

CREATE INDEX IF NOT EXISTS idx_v5149_movement_store_product_lot
    ON catalog_schema.inventory_movements
       (store_id, merchant_product_id, lot_id);

-- =====================================================================
-- 4. Stock document line: snapshot don vi giao dich + lo
-- =====================================================================
ALTER TABLE catalog_schema.stock_receipt_items
    ADD COLUMN IF NOT EXISTS unit_code varchar(32),
    ADD COLUMN IF NOT EXISTS conversion_rate numeric(19, 6),
    ADD COLUMN IF NOT EXISTS base_unit_code varchar(32),
    ADD COLUMN IF NOT EXISTS base_quantity numeric(19, 4),
    ADD COLUMN IF NOT EXISTS lot_id varchar(255);

ALTER TABLE catalog_schema.stock_transfer_items
    ADD COLUMN IF NOT EXISTS unit_code varchar(32),
    ADD COLUMN IF NOT EXISTS conversion_rate numeric(19, 6),
    ADD COLUMN IF NOT EXISTS base_unit_code varchar(32),
    ADD COLUMN IF NOT EXISTS base_quantity numeric(19, 4),
    ADD COLUMN IF NOT EXISTS lot_id varchar(255);

ALTER TABLE catalog_schema.stock_issue_items
    ADD COLUMN IF NOT EXISTS unit_code varchar(32),
    ADD COLUMN IF NOT EXISTS conversion_rate numeric(19, 6),
    ADD COLUMN IF NOT EXISTS base_unit_code varchar(32),
    ADD COLUMN IF NOT EXISTS base_quantity numeric(19, 4),
    ADD COLUMN IF NOT EXISTS lot_id varchar(255);

-- Kiem ke: system/actual/difference_quantity hien huu la so co so,
-- chi them dinh danh don vi + lo, khong base_quantity trung nghia.
ALTER TABLE catalog_schema.stock_take_adjustment_items
    ADD COLUMN IF NOT EXISTS unit_code varchar(32),
    ADD COLUMN IF NOT EXISTS conversion_rate numeric(19, 6),
    ADD COLUMN IF NOT EXISTS base_unit_code varchar(32),
    ADD COLUMN IF NOT EXISTS lot_id varchar(255);

-- =====================================================================
-- 5. LotBalance precision: numeric(15,4) -> numeric(19,4)
-- =====================================================================
ALTER TABLE catalog_schema.lot_balances
    ALTER COLUMN on_hand_qty TYPE numeric(19, 4),
    ALTER COLUMN reserved_qty TYPE numeric(19, 4);

-- =====================================================================
-- 6. OrderItem: snapshot phan loai VAT dong (VatClassificationApi)
--    vat_rate hien huu = rateFraction, taxable_base/vat_amount/
--    tax_category/tax_rate_code/tax_rule_*/legal_reference giu vai.
-- =====================================================================
ALTER TABLE order_schema.order_items
    ADD COLUMN IF NOT EXISTS vat_classification_code varchar(32),
    ADD COLUMN IF NOT EXISTS vat_tax_treatment varchar(16),
    ADD COLUMN IF NOT EXISTS vat_rate_percent numeric(5, 2),
    ADD COLUMN IF NOT EXISTS vat_einvoice_tax_code varchar(32);

-- =====================================================================
-- 7. Thanh toan ket hop toi da 2 phuong thuc
-- =====================================================================
CREATE TABLE IF NOT EXISTS order_schema.order_payment_allocations (
    id uuid NOT NULL,
    order_id uuid NOT NULL,
    merchant_id varchar(255) NOT NULL,
    store_id varchar(255) NOT NULL,
    payment_method varchar(32) NOT NULL,
    amount numeric(19, 4) NOT NULL,
    sequence_no integer NOT NULL,
    reference varchar(255),
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_order_payment_allocations PRIMARY KEY (id),
    CONSTRAINT fk_order_payment_allocations_order
        FOREIGN KEY (order_id) REFERENCES order_schema.orders (id),
    CONSTRAINT uk_order_payment_allocations_order_sequence
        UNIQUE (order_id, sequence_no),
    CONSTRAINT ck_v5149_payment_allocation_method
        CHECK (payment_method IN ('CASH', 'MANUAL_TRANSFER', 'DEBT')),
    CONSTRAINT ck_v5149_payment_allocation_sequence
        CHECK (sequence_no IN (1, 2)),
    CONSTRAINT ck_v5149_payment_allocation_amount
        CHECK (amount >= 0)
);

CREATE INDEX IF NOT EXISTS idx_v5149_payment_allocation_order
    ON order_schema.order_payment_allocations (order_id);

-- =====================================================================
-- 8. CHECK snapshot all-or-none (idempotent: chi them khi chua co)
--    Dong lich su ca nhom NULL qua duoc; ghi mot phan bi chan.
-- =====================================================================
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_v5149_cart_line_unit_snapshot'
                     AND conrelid = 'order_schema.cart_lines'::regclass) THEN
        ALTER TABLE order_schema.cart_lines
            ADD CONSTRAINT ck_v5149_cart_line_unit_snapshot CHECK (
                (unit_code IS NULL AND conversion_rate IS NULL
                    AND base_unit_code IS NULL AND base_quantity IS NULL)
                OR (unit_code IS NOT NULL AND conversion_rate IS NOT NULL AND conversion_rate >= 1
                    AND base_unit_code IS NOT NULL
                    AND base_quantity IS NOT NULL AND base_quantity >= 0));
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_v5149_hold_line_unit_snapshot'
                     AND conrelid = 'catalog_schema.inventory_hold_lines'::regclass) THEN
        ALTER TABLE catalog_schema.inventory_hold_lines
            ADD CONSTRAINT ck_v5149_hold_line_unit_snapshot CHECK (
                (unit_code IS NULL AND transaction_quantity IS NULL
                    AND conversion_rate IS NULL AND base_unit_code IS NULL
                    AND base_quantity IS NULL)
                OR (unit_code IS NOT NULL
                    AND transaction_quantity IS NOT NULL
                    AND conversion_rate IS NOT NULL AND conversion_rate >= 1
                    AND base_unit_code IS NOT NULL
                    AND base_quantity IS NOT NULL AND base_quantity = quantity));
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_v5149_movement_unit_snapshot'
                     AND conrelid = 'catalog_schema.inventory_movements'::regclass) THEN
        ALTER TABLE catalog_schema.inventory_movements
            ADD CONSTRAINT ck_v5149_movement_unit_snapshot CHECK (
                (unit_code IS NULL AND transaction_quantity IS NULL
                    AND conversion_rate IS NULL AND base_unit_code IS NULL)
                OR (unit_code IS NOT NULL
                    AND transaction_quantity IS NOT NULL
                    AND conversion_rate IS NOT NULL AND conversion_rate >= 1
                    AND base_unit_code IS NOT NULL));
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_v5149_receipt_item_unit_snapshot'
                     AND conrelid = 'catalog_schema.stock_receipt_items'::regclass) THEN
        ALTER TABLE catalog_schema.stock_receipt_items
            ADD CONSTRAINT ck_v5149_receipt_item_unit_snapshot CHECK (
                (unit_code IS NULL AND conversion_rate IS NULL
                    AND base_unit_code IS NULL AND base_quantity IS NULL)
                OR (unit_code IS NOT NULL AND conversion_rate IS NOT NULL AND conversion_rate >= 1
                    AND base_unit_code IS NOT NULL
                    AND base_quantity IS NOT NULL AND base_quantity >= 0));
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_v5149_transfer_item_unit_snapshot'
                     AND conrelid = 'catalog_schema.stock_transfer_items'::regclass) THEN
        ALTER TABLE catalog_schema.stock_transfer_items
            ADD CONSTRAINT ck_v5149_transfer_item_unit_snapshot CHECK (
                (unit_code IS NULL AND conversion_rate IS NULL
                    AND base_unit_code IS NULL AND base_quantity IS NULL)
                OR (unit_code IS NOT NULL AND conversion_rate IS NOT NULL AND conversion_rate >= 1
                    AND base_unit_code IS NOT NULL
                    AND base_quantity IS NOT NULL AND base_quantity >= 0));
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_v5149_issue_item_unit_snapshot'
                     AND conrelid = 'catalog_schema.stock_issue_items'::regclass) THEN
        ALTER TABLE catalog_schema.stock_issue_items
            ADD CONSTRAINT ck_v5149_issue_item_unit_snapshot CHECK (
                (unit_code IS NULL AND conversion_rate IS NULL
                    AND base_unit_code IS NULL AND base_quantity IS NULL)
                OR (unit_code IS NOT NULL AND conversion_rate IS NOT NULL AND conversion_rate >= 1
                    AND base_unit_code IS NOT NULL
                    AND base_quantity IS NOT NULL AND base_quantity >= 0));
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_v5149_take_item_unit_snapshot'
                     AND conrelid = 'catalog_schema.stock_take_adjustment_items'::regclass) THEN
        ALTER TABLE catalog_schema.stock_take_adjustment_items
            ADD CONSTRAINT ck_v5149_take_item_unit_snapshot CHECK (
                (unit_code IS NULL AND conversion_rate IS NULL
                    AND base_unit_code IS NULL)
                OR (unit_code IS NOT NULL AND conversion_rate IS NOT NULL AND conversion_rate >= 1
                    AND base_unit_code IS NOT NULL));
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_v5149_order_item_vat_snapshot'
                     AND conrelid = 'order_schema.order_items'::regclass) THEN
        ALTER TABLE order_schema.order_items
            ADD CONSTRAINT ck_v5149_order_item_vat_snapshot CHECK (
                (vat_classification_code IS NULL
                    AND vat_tax_treatment IS NULL
                    AND vat_rate_percent IS NULL
                    AND vat_einvoice_tax_code IS NULL)
                OR (vat_classification_code IS NOT NULL
                    AND vat_tax_treatment = 'TAXABLE'
                    AND vat_rate_percent IS NOT NULL AND vat_rate_percent BETWEEN 0 AND 100)
                OR (vat_classification_code IS NOT NULL
                    AND vat_tax_treatment IN ('EXEMPT', 'NOT_DECLARED')
                    AND vat_rate_percent IS NULL));
    END IF;
END $$;

-- =====================================================================
-- 9. NOTICE du lieu lich su thieu snapshot (khong backfill suy dien)
-- =====================================================================
DO $$
DECLARE
    n_cart bigint;
    n_hold bigint;
    n_movement bigint;
    n_receipt bigint;
    n_transfer bigint;
    n_issue bigint;
    n_take bigint;
    n_order_item bigint;
BEGIN
    SELECT count(*) INTO n_cart FROM order_schema.cart_lines
     WHERE unit_code IS NULL;
    SELECT count(*) INTO n_hold FROM catalog_schema.inventory_hold_lines
     WHERE unit_code IS NULL;
    SELECT count(*) INTO n_movement FROM catalog_schema.inventory_movements
     WHERE unit_code IS NULL;
    SELECT count(*) INTO n_receipt FROM catalog_schema.stock_receipt_items
     WHERE unit_code IS NULL;
    SELECT count(*) INTO n_transfer FROM catalog_schema.stock_transfer_items
     WHERE unit_code IS NULL;
    SELECT count(*) INTO n_issue FROM catalog_schema.stock_issue_items
     WHERE unit_code IS NULL;
    SELECT count(*) INTO n_take
      FROM catalog_schema.stock_take_adjustment_items
     WHERE unit_code IS NULL;
    SELECT count(*) INTO n_order_item FROM order_schema.order_items
     WHERE vat_classification_code IS NULL;

    RAISE NOTICE 'V5_149 legacy rows without unit/VAT snapshot: cart_lines=%, inventory_hold_lines=%, inventory_movements=%, stock_receipt_items=%, stock_transfer_items=%, stock_issue_items=%, stock_take_adjustment_items=%, order_items_vat=%',
        n_cart, n_hold, n_movement, n_receipt, n_transfer, n_issue,
        n_take, n_order_item;
END $$;
