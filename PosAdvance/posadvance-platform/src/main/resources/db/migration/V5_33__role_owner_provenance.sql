-- Chuẩn bị ownership. Không suy Group từ BUSINESS; không xóa liên kết cũ.
ALTER TABLE authorization_schema.business_roles
    ADD COLUMN IF NOT EXISTS owner_scope varchar(16),
    ADD COLUMN IF NOT EXISTS owner_id varchar(255),
    ADD COLUMN IF NOT EXISTS created_scope varchar(16),
    ADD COLUMN IF NOT EXISTS created_space_id varchar(255),
    ADD COLUMN IF NOT EXISTS created_by_member varchar(255);

CREATE INDEX IF NOT EXISTS idx_business_role_owner_scope
    ON authorization_schema.business_roles(owner_scope, owner_id, role_scope, status);

-- Initial Role do hệ thống quản lý theo chính entity hiện có.
UPDATE authorization_schema.business_roles
SET owner_scope = 'SYSTEM'
WHERE initial_role = true AND owner_scope IS NULL;

-- Chỉ backfill Role riêng có đúng một Merchant ACTIVE, Merchant đó chưa thuộc Group.
-- Role có nhiều liên kết, thuộc Group hoặc thiếu bằng chứng vẫn để NULL và bị DENY.
UPDATE authorization_schema.business_roles role
SET owner_scope = 'MERCHANT', owner_id = owners.merchant_id
FROM (
    SELECT link.role_id, min(link.merchant_id) AS merchant_id
    FROM authorization_schema.merchant_roles_assignment link
    WHERE link.status = 'ACTIVE'
    GROUP BY link.role_id
    HAVING count(DISTINCT link.merchant_id) = 1
) owners
WHERE role.role_id = owners.role_id AND role.initial_role = false AND role.owner_scope IS NULL
  AND NOT EXISTS (
      SELECT 1 FROM merchants_schema.merchant_group_assignments group_link
      WHERE group_link.merchant_id = owners.merchant_id
  );
