-- WP03 R4: exact permissions consumed by four LOC04 UAT failing views.
-- UI evidence: permissions.ts, dashboard.navigation.ts, ViewActionCatalogue.
-- Runtime evidence:
-- MemberWorkingController and MemberWorkingQueryApiImpl.requirePlace:
-- MEMBERSHIP_DIRECTORY (read only, branch checked independently).
-- FinanceManagementController.getOverview/getStoreSummary: FINANCIAL_REPORT.
-- SettlementEvidenceService.read/export + PaymentSearchService:
-- PAYMENT_RECONCILIATION (read/export, not payment mutation).
-- CashShiftService.capability/list/pending/open: CASH_SHIFT_OPERATION
-- (own cash shift, Store/actor and operational shift checks remain).
-- Scope from actual consumer: merchant-level directory/report/reconciliation,
-- Store-level own cash shift. Existing GROUP/MERCHANT/STORE metadata is not
-- overwritten. Do not classify an alias as redelegable without review.
-- Explicit owner baseline only, no blanket grant or role bypass.
SET LOCAL lock_timeout = '5s';
LOCK TABLE authorization_schema.business_roles, authorization_schema.permissions,
           authorization_schema.role_permissions_assignment IN SHARE ROW EXCLUSIVE MODE;

CREATE TEMP TABLE wp03_r4_owner_required (
 code text PRIMARY KEY, resource text NOT NULL, action text NOT NULL,
 permission_scope text NOT NULL, description text NOT NULL
) ON COMMIT DROP;

INSERT INTO wp03_r4_owner_required VALUES
 ('MEMBERSHIP_DIRECTORY','MEMBERSHIP','DIRECTORY','MERCHANT','Tra cứu nhân sự và lịch sử làm việc trong phạm vi được phép'),
 ('FINANCIAL_REPORT','FINANCE','REPORT','MERCHANT','Xem tổng quan và báo cáo tài chính trong phạm vi được phép'),
 ('PAYMENT_RECONCILIATION','FINANCE','RECONCILIATION','MERCHANT','Tra cứu và xuất đối soát thanh toán trong phạm vi được phép'),
 ('CASH_SHIFT_OPERATION','CASH_SHIFT','OPERATION','STORE','Thao tác ca tiền mặt cá nhân trong cửa hàng được phép');

-- Missing compatibility definitions are reserved for the system-owned
-- initial Group Owner baseline. NULL classification intentionally cannot
-- be delegated through ordinary role management. Do not change an existing
-- classification, status, ownership, scope or semantic definition.
INSERT INTO authorization_schema.permissions
 (permission_id,code,resource,action,description,service_code,status,permission_scope,
  delegable,grant_classification,created_at,updated_at)
SELECT 'wp03-r4-'||lower(code),code,resource,action,description,'POSADVANCE','ACTIVE',
       permission_scope,false,NULL,now(),now()
FROM wp03_r4_owner_required
ON CONFLICT (code) DO NOTHING;

DO $$
DECLARE owner_role_id text;
DECLARE conflicts text;
BEGIN
 SELECT role_id INTO STRICT owner_role_id
 FROM authorization_schema.business_roles
 WHERE code='GROUP_OWNER' AND merchant_id IS NULL AND owner_id IS NULL
   AND owner_scope='SYSTEM' AND role_scope='GROUP' AND initial_role
   AND status='ACTIVE' AND NOT is_system_role AND NOT system_assignable;

 -- An existing code can have a narrower valid business scope; do not widen
 -- it. Cash shift operation must be Store scoped. A conflicting existing
 -- resource/action, inactive permission, protected system/service permission
 -- or unclassified scope must be reviewed, never silently overwritten.
 SELECT string_agg(p.code || ' [scope=' || coalesce(p.permission_scope,'NULL')
      || ',resource=' || coalesce(p.resource,'NULL') || ',action=' || coalesce(p.action,'NULL')
      || ',classification=' || coalesce(p.grant_classification,'NULL')
      || ',status=' || coalesce(p.status,'NULL') || ']', '; ' ORDER BY p.code)
 INTO conflicts
 FROM wp03_r4_owner_required s
 JOIN authorization_schema.permissions p ON p.code=s.code
 WHERE p.status IS DISTINCT FROM 'ACTIVE'
    OR p.permission_scope IS NULL
    OR (s.permission_scope='STORE' AND p.permission_scope <> 'STORE')
    OR (s.permission_scope='MERCHANT' AND p.permission_scope NOT IN ('GROUP','MERCHANT','STORE'))
    OR p.resource IS DISTINCT FROM s.resource
    OR p.action IS DISTINCT FROM s.action
    OR (p.grant_classification IS NOT NULL
        AND p.grant_classification NOT IN ('REDELEGABLE','PROTECTED'));
 IF conflicts IS NOT NULL THEN
    RAISE EXCEPTION 'R4 permission metadata conflict: %', conflicts;
 END IF;

 INSERT INTO authorization_schema.role_permissions_assignment
 (role_permission_id,role_id,permission_id,active,created_at,created_by)
 SELECT gen_random_uuid()::text,owner_role_id,p.permission_id,true,now(),'WP03-RBAC-R4'
 FROM wp03_r4_owner_required s
 JOIN authorization_schema.permissions p ON p.code=s.code
 ON CONFLICT (role_id,permission_id) DO NOTHING;

 -- Existing inactive links are deliberately not reactivated.
 SELECT string_agg(s.code,', ' ORDER BY s.code) INTO conflicts
 FROM wp03_r4_owner_required s
 WHERE NOT EXISTS (
    SELECT 1 FROM authorization_schema.permissions p
    JOIN authorization_schema.role_permissions_assignment l ON l.permission_id=p.permission_id
    WHERE p.code=s.code AND l.role_id=owner_role_id AND l.active AND p.status='ACTIVE'
 );
 IF conflicts IS NOT NULL THEN
    RAISE EXCEPTION 'R4 required owner permissions missing or inactive: %', conflicts;
 END IF;
END $$;
