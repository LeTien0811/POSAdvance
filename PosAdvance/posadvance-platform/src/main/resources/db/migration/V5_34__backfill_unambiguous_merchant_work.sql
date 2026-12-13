-- Chỉ chuyển phân công Merchant có đủ bằng chứng; các trường hợp khác vẫn DENY.
-- Không tạo lịch sử giả, không xóa hoặc sửa phân công cũ.
INSERT INTO membership_schema.member_working_context
    (working_id, member_id, working_space_id, working_scope, member_type, role_id,
     working_start, working_end, time_zone_id, working_status, created_by, created_at, updated_at, version)
SELECT a.member_merchant_assignment_id, a.member_id, a.merchant_id, 'MERCHANT',
       CASE a.membership_type WHEN 'MERCHANT_OWNER' THEN 'OWNER' ELSE 'STAFF' END,
       role_link.role_id, term.start_date, term.end_date, term.time_zone_id, a.working_status,
       a.assigned_by, a.created_at, a.updated_at, 0
FROM membership_schema.member_merchant_assignment a
JOIN membership_schema.membership member ON member.membership_id = a.member_id
JOIN LATERAL (
    SELECT min(link.role_id) AS role_id
    FROM membership_schema.membership_roles_assignment link
    WHERE link.membership_id = a.member_id
      AND link.work_assignment_domain = 'MERCHANT'
      AND link.work_assignment_id = a.member_merchant_assignment_id
      AND link.status = 'ACTIVE' AND link.revoked_at IS NULL
    HAVING count(*) = 1
) role_link ON true
JOIN authorization_schema.business_roles role ON role.role_id = role_link.role_id AND role.status = 'ACTIVE'
JOIN LATERAL (
    SELECT t.start_date, t.end_date, t.time_zone_id
    FROM membership_schema.work_terms t
    WHERE t.assignment_domain = 'MERCHANT' AND t.assignment_id = a.member_merchant_assignment_id
    ORDER BY t.revision DESC LIMIT 1
) term ON true
JOIN pg_timezone_names zone ON zone.name = term.time_zone_id
WHERE a.working_scope = 'MERCHANT'
  AND a.membership_type IN ('MERCHANT_OWNER', 'MERCHANT_STAFF')
  AND a.working_status IN ('PENDING', 'WORKING')
  AND a.assigned_by IS NOT NULL AND a.created_at IS NOT NULL
  AND term.start_date IS NOT NULL AND (term.end_date IS NULL OR term.end_date > term.start_date)
  AND ((role.initial_role = true AND role.owner_scope = 'SYSTEM' AND role.owner_id IS NULL)
       OR (role.initial_role = false AND role.owner_scope = 'MERCHANT' AND role.owner_id = a.merchant_id))
  AND NOT EXISTS (SELECT 1 FROM merchants_schema.merchant_group_assignments g WHERE g.merchant_id = a.merchant_id)
  AND (SELECT count(*) FROM membership_schema.member_merchant_assignment other
       WHERE other.member_id = a.member_id AND other.working_status IN ('PENDING', 'WORKING')) = 1
  AND NOT EXISTS (SELECT 1 FROM membership_schema.store_membership_assignment s
       WHERE s.membership_id = a.member_id AND s.working_status IN ('PENDING', 'WORKING'))
  AND NOT EXISTS (SELECT 1 FROM membership_schema.group_member_assignment g
       WHERE g.member_id = a.member_id AND g.working_status IN ('PENDING', 'WORKING'));
