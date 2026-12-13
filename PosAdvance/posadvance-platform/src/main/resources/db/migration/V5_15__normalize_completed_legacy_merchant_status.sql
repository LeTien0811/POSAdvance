-- Older successful setup-wizard records omitted Merchant.status. Current MerchantService
-- creates ACTIVE merchants. Preserve that established bootstrap state only where BOTH
-- an ACTIVE Owner membership and an ACTIVE Store already exist. Never change explicit
-- inactive states, unresolved merchants, identities, roles, permissions or assignments.
WITH normalized AS (
 UPDATE merchants_schema.merchant m SET status='ACTIVE', updated_at=now()
 WHERE m.status IS NULL
   AND EXISTS (SELECT 1 FROM merchants_schema.merchant_membership mm WHERE mm.merchant_id=m.merchant_id AND mm.membership_type='MERCHANT_OWNER' AND mm.status='ACTIVE')
   AND EXISTS (SELECT 1 FROM merchants_schema.stores s WHERE s.merchant_id=m.merchant_id AND s.status='ACTIVE')
 RETURNING m.merchant_id
)
INSERT INTO authorization_schema.role_change_audit
 (audit_id,merchant_id,actor_membership_id,actor_kind,action,before_state,after_state,reason,correlation_id,created_at)
SELECT gen_random_uuid()::text,merchant_id,NULL,'SYSTEM','NORMALIZE_LEGACY_MERCHANT_STATUS',
 '{"status":null}'::jsonb,'{"status":"ACTIVE","evidence":"existing ACTIVE Owner and Store"}'::jsonb,
 'Flyway V5.15: preserve completed legacy setup-wizard bootstrap; no access grants',gen_random_uuid()::text,now()
FROM normalized;
