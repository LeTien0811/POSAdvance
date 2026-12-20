-- V5_150: Dot 6 Order/POS/Inventory/Stock, 6A-2 — han giu ton tuong
-- minh expires_at cho inventory_holds + index cho job don het han.
--
-- Nen: nhanh muse/order-pos-inventory-dot6 @ 97db383 (6A-1b, migration
-- max V5_149). Dot 6 lay so tu V5_149; DOT (Codex) ne V5_160+ neu co
-- migration rieng. Commit nay IMPLEMENTED_UNVERIFIED, tests NOT_RUN
-- phia Muse (khong Java/Maven/PostgreSQL local), cho cong Owner.
--
-- Truoc 6A-2 han giu ton suy ra tu created_at + TTL thanh toan cau hinh
-- (inventory.reservation.payment-ttl-minutes, mac dinh 30 phut). Tu
-- 6A-2 moi hold ghi expires_at tuong minh luc tao (Freeze 15 phut o
-- 6A-4 truyen han rieng), availability loc expires_at > now nen hold
-- qua han khong tru kha dung du job don chua chay; job moi phut chuyen
-- HELD qua han sang EXPIRED va nha lo dung mot lan.
-- Backfill dong cu: created_at + 30 phut (TTL mac dinh hien hanh).
-- Neu cau hinh TTL tren moi truong khac 30, hold HELD cu co the het
-- han som/muon hon y dinh cu toi da chenh lech cau hinh; NOTICE ben
-- duoi dem hold HELD da qua han ngay sau backfill de Owner doc.
-- Khong DROP, khong sua migration da chay.

SET LOCAL lock_timeout = '5s';

ALTER TABLE catalog_schema.inventory_holds
    ADD COLUMN IF NOT EXISTS expires_at timestamptz;

UPDATE catalog_schema.inventory_holds
SET expires_at = created_at + interval '30 minutes'
WHERE expires_at IS NULL;

ALTER TABLE catalog_schema.inventory_holds
    ALTER COLUMN expires_at SET NOT NULL;

CREATE INDEX IF NOT EXISTS idx_inventory_hold_due_expiry
    ON catalog_schema.inventory_holds (status, expires_at);

DO $$
DECLARE
    held_total bigint;
    held_already_due bigint;
BEGIN
    SELECT count(*) INTO held_total
    FROM catalog_schema.inventory_holds WHERE status = 'HELD';
    SELECT count(*) INTO held_already_due
    FROM catalog_schema.inventory_holds
    WHERE status = 'HELD' AND expires_at <= now();
    RAISE NOTICE 'V5_150 inventory_holds HELD total=%, already due after backfill=% (job expire se don trong lan chay dau)',
        held_total, held_already_due;
END $$;
