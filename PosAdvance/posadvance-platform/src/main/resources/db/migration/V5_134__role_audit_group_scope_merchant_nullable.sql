-- V5_134: audit role o WorkingContext GROUP khong co Merchant dich.
-- Truoc day role_change_audit.merchant_id NOT NULL (V5_13) trong khi
-- group_id chi duoc them o V5_37, nen tao/sao chep/sua role tai context
-- GROUP ghi merchant_id NULL + group_id dung nghia bi DB chan. Khong gan
-- merchant gia: merchant_id duoc phep NULL khi audit thuoc Group, va
-- CHECK bao dam moi ban ghi van co it nhat mot pham vi to chuc
-- (merchant_id hoac group_id). Du lieu cu khong doi.
ALTER TABLE authorization_schema.role_change_audit
    ALTER COLUMN merchant_id DROP NOT NULL;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'role_change_audit_scope_present'
          AND conrelid = 'authorization_schema.role_change_audit'::regclass
    ) THEN
        ALTER TABLE authorization_schema.role_change_audit
            ADD CONSTRAINT role_change_audit_scope_present
            CHECK (merchant_id IS NOT NULL OR group_id IS NOT NULL);
    END IF;
END $$;
