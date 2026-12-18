-- MB-01 script rà soát SĐT (CHỈ ĐỌC). Chạy trước V5_123 trên DB có dữ liệu thật.
-- Chuẩn hóa đồng nhất với migration: bỏ [\s.\-()] -> +840/+84 thành 0 -> rỗng thành NULL.
-- Nếu mục 3 có dòng: DỪNG, báo Owner quyết định, không tự sửa/xóa số trùng thật.

-- 1) Tổng quan dạng dữ liệu cũ
SELECT count(*) FILTER (WHERE phone IS NULL) AS phone_null,
       count(*) FILTER (WHERE phone IS NOT NULL AND regexp_replace(phone, '[\s.\-()]', '', 'g') = '') AS phone_empty_after_strip,
       count(*) FILTER (WHERE phone LIKE '+84%') AS phone_plus84,
       count(*) FILTER (WHERE phone ~ '[\s.\-()]') AS phone_with_separators
FROM membership_schema.membership;

-- 2) Các dòng sẽ được chuẩn hóa (phone hiện tại khác dạng chuẩn)
SELECT membership_id, subject, status, phone, normalized
FROM (
    SELECT membership_id, subject, status, phone,
           CASE WHEN stripped = '' THEN NULL
                WHEN stripped LIKE '+840%' THEN '0' || substring(stripped FROM 5)
                WHEN stripped LIKE '+84%' THEN '0' || substring(stripped FROM 4)
                ELSE stripped END AS normalized
    FROM (
        SELECT membership_id, subject, status, phone,
               regexp_replace(phone, '[\s.\-()]', '', 'g') AS stripped
        FROM membership_schema.membership
        WHERE phone IS NOT NULL
    ) AS s
) AS n
WHERE phone IS DISTINCT FROM normalized
ORDER BY normalized NULLS FIRST, membership_id;

-- 3) Nhóm trùng sau chuẩn hóa (kể cả member khóa/đình chỉ) — có dòng là phải dừng chờ Owner
SELECT normalized, count(*) AS duplicate_count,
       array_agg(membership_id ORDER BY membership_id) AS membership_ids,
       array_agg(status ORDER BY membership_id) AS statuses
FROM (
    SELECT membership_id, status,
           CASE WHEN stripped = '' THEN NULL
                WHEN stripped LIKE '+840%' THEN '0' || substring(stripped FROM 5)
                WHEN stripped LIKE '+84%' THEN '0' || substring(stripped FROM 4)
                ELSE stripped END AS normalized
    FROM (
        SELECT membership_id, status,
               regexp_replace(phone, '[\s.\-()]', '', 'g') AS stripped
        FROM membership_schema.membership
        WHERE phone IS NOT NULL
    ) AS s
) AS n
WHERE normalized IS NOT NULL
GROUP BY normalized
HAVING count(*) > 1
ORDER BY normalized;
