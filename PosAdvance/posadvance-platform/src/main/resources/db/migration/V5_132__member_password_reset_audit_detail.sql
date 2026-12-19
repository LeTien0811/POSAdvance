-- Đặt lại mật khẩu member (commit 2/3): chi tiết audit reset + chủ
-- claim, additive only. V5_131 đã mở CHECK action và tạo bảng state;
-- migration này bổ sung cột engine cần để ghi vết và đếm chống spam:
-- masked_email = email đích dạng đã che khi gửi thành công (không bao
--                giờ lưu email raw/link/token/mật khẩu vào audit).
-- error_code   = mã lỗi dispatch khi PASSWORD_RESET_FAILED.
-- ambiguous    = lần FAILED mơ hồ (timeout sau execute-actions, mail
--                có thể đã gửi) thì tính vào cooldown/trần như lần đã
--                gửi; FAILED chắc chắn chưa gửi (ambiguous=false)
--                không tính.
-- claimed_by_membership_id / claim_correlation_id = actor đang giữ
-- claim và correlation của lần bấm đó, để trần 20 lần/1h/actor tính
-- cả claim đang hoạt động và để TX2 chỉ nhả/kéo dài claim của chính nó.
ALTER TABLE membership_schema.member_profile_audit
    ADD COLUMN masked_email text,
    ADD COLUMN error_code text,
    ADD COLUMN ambiguous boolean NOT NULL DEFAULT false;

ALTER TABLE membership_schema.member_password_reset_state
    ADD COLUMN claimed_by_membership_id text,
    ADD COLUMN claim_correlation_id text;

CREATE INDEX idx_member_password_reset_state_claimed_by
    ON membership_schema.member_password_reset_state
        (claimed_by_membership_id, claimed_until)
    WHERE claimed_until IS NOT NULL;
