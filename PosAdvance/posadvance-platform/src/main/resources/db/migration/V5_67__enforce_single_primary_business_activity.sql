-- Bổ sung partial unique index bảo đảm mỗi Store và mỗi Merchant có tối đa một ngành nghề chính (is_primary = true),
-- ngăn race condition khi gán ngành nghề đồng thời mà không sửa đổi migration V5_66 đã áp dụng.

CREATE UNIQUE INDEX IF NOT EXISTS uq_store_business_activities_primary_per_store
    ON merchants_schema.store_business_activities (store_id)
    WHERE is_primary = true;

CREATE UNIQUE INDEX IF NOT EXISTS uq_merchant_business_activities_primary_per_merchant
    ON merchants_schema.merchant_business_activities (merchant_id)
    WHERE is_primary = true;
