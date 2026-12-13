-- Group cũ chưa rõ lifecycle: giữ NULL để chặn sử dụng cho đến khi đối soát.
ALTER TABLE group_schema.business_groups
    ADD COLUMN IF NOT EXISTS status varchar(16),
    ADD COLUMN IF NOT EXISTS created_by_member varchar(255);
ALTER TABLE group_schema.business_groups
    ADD CONSTRAINT ck_business_group_status CHECK (status IS NULL OR status IN ('ACTIVE', 'INACTIVE'));
