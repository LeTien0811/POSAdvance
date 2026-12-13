-- Chỉ thêm cấu trúc. Lời mời cũ không có bằng chứng kỳ hạn vẫn để NULL và không được tiếp nhận.
ALTER TABLE membership_schema.invitation
    ADD COLUMN IF NOT EXISTS working_start date,
    ADD COLUMN IF NOT EXISTS working_end date,
    ADD COLUMN IF NOT EXISTS working_time_zone varchar(64);

ALTER TABLE membership_schema.invitation
    ADD CONSTRAINT ck_invitation_working_term_dates
    CHECK (working_end IS NULL OR (working_start IS NOT NULL AND working_end > working_start));
