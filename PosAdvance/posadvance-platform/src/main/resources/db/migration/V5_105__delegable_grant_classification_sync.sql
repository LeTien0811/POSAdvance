-- Đồng bộ cột delegable (V5_77) với grant_classification (V5_82, nguồn runtime):
-- mã REDELEGABLE backfill V5_83 trước đây vẫn delegable=false, consumer cũ đọc
-- cột delegable sẽ thấy sai. Chỉ đồng bộ mã đã phân loại; NULL giữ nguyên
-- fail-closed (không suy diễn quyền ủy quyền cho mã chưa phân loại).
UPDATE authorization_schema.permissions
SET delegable = (grant_classification = 'REDELEGABLE')
WHERE grant_classification IS NOT NULL
  AND delegable IS DISTINCT FROM (grant_classification = 'REDELEGABLE');
