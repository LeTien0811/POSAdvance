-- Liên kết trước đây không có trạng thái và chỉ tồn tại sau chấp thuận;
-- chỉ đánh dấu ACTIVE khi có đủ bằng chứng người duyệt và thời điểm duyệt.
ALTER TABLE merchants_schema.merchant_group_assignments
    ADD COLUMN IF NOT EXISTS status varchar(16);
UPDATE merchants_schema.merchant_group_assignments
SET status = 'ACTIVE'
WHERE status IS NULL AND approved_by_membership_id IS NOT NULL AND approved_at IS NOT NULL;

ALTER TABLE merchants_schema.merchant_group_assignments
    ADD CONSTRAINT ck_merchant_group_status CHECK (status IS NULL OR status IN ('ACTIVE', 'INACTIVE'));
CREATE UNIQUE INDEX uq_merchant_group_active
    ON merchants_schema.merchant_group_assignments(merchant_id) WHERE status = 'ACTIVE';
ALTER TABLE merchants_schema.merchant_group_assignments
    DROP CONSTRAINT IF EXISTS uk_merchant_group_merchant;
