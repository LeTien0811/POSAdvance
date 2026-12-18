-- Khóa lạc quan cho permission, đồng đều với business_roles.version:
-- sửa/đổi trạng thái permission phải khớp expectedVersion, lệch trả 409.
ALTER TABLE authorization_schema.permissions
    ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0;
