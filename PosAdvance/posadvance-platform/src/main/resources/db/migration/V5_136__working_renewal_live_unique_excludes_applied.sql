-- V5_136 (commit 3/6 gia hạn WorkingContext): partial unique một đơn gia
-- hạn còn sống cho mỗi working_id. V5_41 đưa cả APPLIED vào tập "sống",
-- nhưng APPLIED là trạng thái terminal: đơn đã áp dụng tạo kỳ mới riêng
-- (working_id mới) và không được chặn lập đơn cho kỳ mới, cũng như không
-- kẹt REJECTED/CANCELLED. Tập sống đúng: DRAFT, PENDING_SIGNATURE,
-- PENDING_APPROVAL, APPROVED. Additive: chỉ thay index, không sửa dữ liệu,
-- không seed quyền mới (gia hạn dùng STAFF_MANAGE/MEMBER_MANAGE đã seed).
DROP INDEX IF EXISTS membership_schema.uq_renewal_live_work;

CREATE UNIQUE INDEX uq_renewal_live_work
    ON membership_schema.member_working_renewal(working_id)
    WHERE status IN ('DRAFT', 'PENDING_SIGNATURE', 'PENDING_APPROVAL', 'APPROVED');
