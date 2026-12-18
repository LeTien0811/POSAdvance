-- Khóa/đình chỉ member (commit 2/4): audit trạng thái ghi before/after
-- trạng thái + mốc hết hạn đình chỉ (kế hoạch mục 7). Additive only,
-- cột nullable nên bản ghi audit cũ và PROFILE_UPDATE/NAME_SYNC không
-- bị ảnh hưởng.
ALTER TABLE membership_schema.member_profile_audit
    ADD COLUMN before_status text,
    ADD COLUMN after_status text,
    ADD COLUMN before_suspended_until timestamptz,
    ADD COLUMN after_suspended_until timestamptz;
