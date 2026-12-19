-- Mời thành viên theo WorkingContext (Commit 1/6): chỉ bổ sung cột, không
-- đổi bảng/engine mời hiện có.
-- last_sent_at: mốc gửi/gửi lại gần nhất để áp cooldown resend 5 phút cho
-- cả Staff/Store (bảng invitation dùng chung) và Group invitation.
-- phone cho Group invitation để contract mời hợp nhất có số điện thoại tùy
-- chọn như Staff/Store; cột phone của bảng invitation đã có sẵn.
ALTER TABLE membership_schema.invitation
    ADD COLUMN IF NOT EXISTS last_sent_at timestamptz;

ALTER TABLE membership_schema.group_invitation
    ADD COLUMN IF NOT EXISTS last_sent_at timestamptz;

ALTER TABLE membership_schema.group_invitation
    ADD COLUMN IF NOT EXISTS phone varchar(40);
