-- Human CHAT access for system-owned initial GROUP_OWNER only.
-- Exact consumers: conversation/views.py, ai_orchestration/views.py, inference_runtime/views.py.
-- V5.83 already classifies these nine codes MERCHANT/REDELEGABLE.
-- Do not add missing/unclassified/system/service codes or reactivate revoked links.
SET LOCAL lock_timeout = '5s';
LOCK TABLE authorization_schema.business_roles, authorization_schema.permissions,
 authorization_schema.role_permissions_assignment IN SHARE ROW EXCLUSIVE MODE;
CREATE TEMP TABLE wp03_owner_chat(code text PRIMARY KEY) ON COMMIT DROP;
INSERT INTO wp03_owner_chat VALUES
 ('machine.availability.read'), ('machine.conversation.use'),
 ('machine.conversation.create'), ('machine.conversation.read'),
 ('machine.conversation.message.create'), ('machine.ai.request.create'),
 ('machine.ai.request.read'), ('machine.ai.request.cancel'), ('machine.ai.result.read');
DO $$
DECLARE v_owner_role_id text;
DECLARE conflicts text;
BEGIN
 SELECT role_id INTO STRICT v_owner_role_id FROM authorization_schema.business_roles
 WHERE code='GROUP_OWNER' AND merchant_id IS NULL AND owner_scope='SYSTEM'
 AND owner_id IS NULL AND role_scope='GROUP' AND initial_role AND status='ACTIVE'
 AND NOT is_system_role AND NOT system_assignable;
 SELECT string_agg(c.code,', ' ORDER BY c.code) INTO conflicts
 FROM wp03_owner_chat c LEFT JOIN authorization_schema.permissions p ON p.code=c.code
 WHERE p.permission_id IS NULL OR p.status IS DISTINCT FROM 'ACTIVE'
 OR p.permission_scope IS DISTINCT FROM 'MERCHANT' OR p.grant_classification IS DISTINCT FROM 'REDELEGABLE';
 IF conflicts IS NOT NULL THEN
 RAISE EXCEPTION 'Owner CHAT permission contract conflict: %',conflicts;
 END IF;
 INSERT INTO authorization_schema.role_permissions_assignment
 (role_permission_id,role_id,permission_id,active,created_at,created_by)
 SELECT gen_random_uuid()::text,v_owner_role_id,p.permission_id,true,now(),'WP03-UI-CHAT'
 FROM wp03_owner_chat c JOIN authorization_schema.permissions p ON p.code=c.code
 ON CONFLICT (role_id,permission_id) DO NOTHING;
 SELECT string_agg(c.code,', ' ORDER BY c.code) INTO conflicts
 FROM wp03_owner_chat c WHERE NOT EXISTS (
 SELECT 1 FROM authorization_schema.permissions p JOIN authorization_schema.role_permissions_assignment l
 ON l.permission_id=p.permission_id WHERE p.code=c.code AND l.role_id=v_owner_role_id AND l.active);
 IF conflicts IS NOT NULL THEN RAISE EXCEPTION 'Owner CHAT grant inactive: %',conflicts; END IF;
END $$;
