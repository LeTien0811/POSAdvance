-- Databases baselined at 5.6 may still carry the V2 legacy NOT NULL constraint.
-- Reapply the already approved V5.4 nullability change without rewriting history
-- or changing any historical identity values. CATALOG identity remains validated
-- through merchant_product_id by OrderItem and the checkout service.
SET LOCAL lock_timeout = '5s';
ALTER TABLE order_schema.order_items ALTER COLUMN variant_id DROP NOT NULL;
