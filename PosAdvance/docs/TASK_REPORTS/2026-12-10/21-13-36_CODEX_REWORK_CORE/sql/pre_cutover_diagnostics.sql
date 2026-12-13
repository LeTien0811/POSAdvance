-- ĐỀ XUẤT READ-ONLY, CHƯA THỰC THI. Chỉ chạy trên bản sao được duyệt.
-- Merchant STORE-scope parent và Store assignment có thể mô tả cùng một công việc;
-- không suy kết quả UNION này là số công việc thực tế nếu chưa đối soát provenance.
SELECT member_id, count(*) AS current_assignments
FROM membership_schema.member_merchant_assignment
WHERE working_status IN ('PENDING', 'WORKING')
GROUP BY member_id HAVING count(*) > 1;

SELECT membership_id, count(*) AS current_assignments
FROM membership_schema.store_membership_assignment
WHERE working_status IN ('PENDING', 'WORKING')
GROUP BY membership_id HAVING count(*) > 1;

SELECT member_id, count(*) AS current_assignments
FROM membership_schema.group_member_assignment
WHERE working_status IN ('PENDING', 'WORKING')
GROUP BY member_id HAVING count(*) > 1;

SELECT membership_id, work_assignment_domain, work_assignment_id, count(*) AS active_roles
FROM membership_schema.membership_roles_assignment
WHERE status = 'ACTIVE' AND revoked_at IS NULL
GROUP BY membership_id, work_assignment_domain, work_assignment_id
HAVING count(*) > 1;

SELECT assignment_id, membership_id, store_id, source_domain, merchant_assignment_id
FROM membership_schema.store_membership_assignment
WHERE source_domain IS NULL OR source_domain NOT IN ('MERCHANT', 'STORE')
   OR (source_domain = 'MERCHANT' AND merchant_assignment_id IS NULL);

SELECT member_merchant_assignment_id, member_id, merchant_id, working_scope
FROM membership_schema.member_merchant_assignment
WHERE working_scope = 'BUSINESS';

SELECT assignment_id, assignment_domain, revision, start_date, end_date, time_zone_id
FROM membership_schema.work_terms
WHERE start_date IS NULL OR time_zone_id IS NULL OR btrim(time_zone_id) = ''
   OR (end_date IS NOT NULL AND end_date <= start_date);

-- Các assignment thiếu Member là lỗi phải xử lý trước khi chuyển dữ liệu.
SELECT a.member_merchant_assignment_id, a.member_id
FROM membership_schema.member_merchant_assignment a
LEFT JOIN membership_schema.membership m ON m.membership_id = a.member_id
WHERE m.membership_id IS NULL;

SELECT a.assignment_id, a.membership_id
FROM membership_schema.store_membership_assignment a
LEFT JOIN membership_schema.membership m ON m.membership_id = a.membership_id
WHERE m.membership_id IS NULL;

-- Thiếu WorkTerm không mặc nhiên là vô thời hạn.
SELECT 'MERCHANT' AS assignment_domain, a.member_merchant_assignment_id AS assignment_id
FROM membership_schema.member_merchant_assignment a
WHERE a.working_status IN ('PENDING', 'WORKING')
  AND NOT EXISTS (
      SELECT 1 FROM membership_schema.work_terms t
      WHERE t.assignment_domain = 'MERCHANT' AND t.assignment_id = a.member_merchant_assignment_id
  )
UNION ALL
SELECT 'STORE', a.assignment_id
FROM membership_schema.store_membership_assignment a
WHERE a.working_status IN ('PENDING', 'WORKING')
  AND NOT EXISTS (
      SELECT 1 FROM membership_schema.work_terms t
      WHERE t.assignment_domain = 'STORE' AND t.assignment_id = a.assignment_id
  );
