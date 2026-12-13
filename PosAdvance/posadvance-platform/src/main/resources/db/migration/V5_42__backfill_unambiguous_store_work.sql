ALTER TABLE membership_schema.member_working_context
    ADD COLUMN legacy_merchant_assignment_id varchar(255);

-- Chỉ chuyển dữ liệu Store có nguồn phân công, Role và kỳ hạn xác định được.
INSERT INTO membership_schema.member_working_context
    (working_id, member_id, working_space_id, working_scope, member_type, role_id,
     working_start, working_end, time_zone_id, working_status, created_by, created_at, version,
     invitation_domain, legacy_merchant_assignment_id)
SELECT s.assignment_id, s.membership_id, s.store_id, 'STORE', 'STAFF', assignment_role.role_id,
       term.start_date, term.end_date, term.time_zone_id, s.working_status, s.assigned_by, s.assigned_at, 0,
       s.source_domain, s.merchant_assignment_id
FROM membership_schema.store_membership_assignment s
JOIN store_schema.store store ON store.store_id = s.store_id AND store.status = 'ACTIVE'
JOIN merchants_schema.merchant_store_assignments binding
    ON binding.store_id = s.store_id AND binding.status = 'ACTIVE'
JOIN LATERAL (
    SELECT min(link.role_id) AS role_id
    FROM membership_schema.membership_roles_assignment link
    WHERE link.membership_id = s.membership_id AND link.work_assignment_id = s.assignment_id
      AND link.work_assignment_domain = 'STORE' AND link.status = 'ACTIVE' AND link.revoked_at IS NULL
    HAVING count(*) = 1
) assignment_role ON true
JOIN authorization_schema.business_roles role
    ON role.role_id = assignment_role.role_id AND role.status = 'ACTIVE' AND role.role_scope = 'STORE'
JOIN LATERAL (
    SELECT t.start_date, t.end_date, t.time_zone_id
    FROM membership_schema.work_terms t
    WHERE t.assignment_domain = 'STORE' AND t.assignment_id = s.assignment_id
    ORDER BY t.revision DESC LIMIT 1
) term ON true
JOIN pg_timezone_names zone ON zone.name = term.time_zone_id
WHERE s.membership_type = 'STORE_STAFF' AND s.working_status IN ('PENDING', 'WORKING')
  AND s.ended_at IS NULL AND (s.working_status <> 'WORKING' OR s.first_activated_at IS NOT NULL)
  AND s.assigned_by IS NOT NULL AND s.assigned_at IS NOT NULL
  AND term.start_date IS NOT NULL AND (term.end_date IS NULL OR term.end_date > term.start_date)
  AND ((role.initial_role AND role.owner_scope = 'SYSTEM' AND role.owner_id IS NULL)
       OR (NOT role.initial_role AND role.owner_scope = 'MERCHANT' AND role.owner_id = binding.merchant_id))
  AND (SELECT count(*) FROM membership_schema.store_membership_assignment other
       WHERE other.membership_id = s.membership_id AND other.working_status IN ('PENDING', 'WORKING')) = 1
  AND NOT EXISTS (SELECT 1 FROM membership_schema.group_member_assignment g
         WHERE g.member_id = s.membership_id AND g.working_status IN ('PENDING', 'WORKING'))
  AND NOT EXISTS (SELECT 1 FROM membership_schema.member_working_context w
         WHERE w.member_id = s.membership_id AND w.working_status IN ('PENDING', 'WORKING'))
  AND NOT EXISTS (SELECT 1 FROM membership_schema.member_merchant_assignment a
         WHERE a.member_id = s.membership_id AND a.working_status IN ('PENDING', 'WORKING')
           AND (s.merchant_assignment_id IS NULL OR a.member_merchant_assignment_id <> s.merchant_assignment_id))
  AND ((s.source_domain = 'STORE' AND s.merchant_assignment_id IS NULL)
       OR (s.source_domain = 'MERCHANT' AND EXISTS (
           SELECT 1 FROM membership_schema.member_merchant_assignment a
           WHERE a.member_merchant_assignment_id = s.merchant_assignment_id AND a.member_id = s.membership_id
             AND a.merchant_id = binding.merchant_id AND a.working_scope = 'STORE'
             AND a.membership_type = 'MERCHANT_STAFF' AND a.working_status = s.working_status
             AND a.ended_at IS NULL)));
