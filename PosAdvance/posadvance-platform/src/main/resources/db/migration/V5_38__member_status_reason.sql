-- Không gán lý do cho dữ liệu INACTIVE cũ khi chưa có bằng chứng.
ALTER TABLE membership_schema.membership
    ADD COLUMN IF NOT EXISTS status_reason varchar(64);
