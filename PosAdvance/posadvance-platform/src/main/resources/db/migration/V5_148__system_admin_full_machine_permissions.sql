-- V5_148: Cấp toàn bộ quyền AI canonical (machine.*) cho SYSTEM_ADMIN.
-- Quyết định Owner 2026-12-20: SYSTEM_ADMIN giữ full 64 mã machine.* hiện có
-- trong catalogue, gồm 43 mã quản trị SYSTEM_ONLY, 15 mã AI người dùng scope
-- MERCHANT/REDELEGABLE và 6 mã SERVICE_ONLY. Không đổi scope/classification
-- của 15 mã MERCHANT để không phá grant AI của Chuỗi Kinh Doanh; phía Core
-- nhận diện ngoại lệ machine.* khi tính quyền hiệu lực cho System Role.
-- Migration này sửa lệch grant trên DB hiện hữu: tạo mã canonical còn thiếu,
-- kích hoạt lại permission + assignment đã bị tắt, và assert đủ 64/64.
-- Không gán role cho user, không cấp cho SYSTEM_AUDITOR hay role nghiệp vụ.

SET LOCAL lock_timeout = '5s';

LOCK TABLE authorization_schema.business_roles,
           authorization_schema.permissions,
           authorization_schema.role_permissions_assignment
IN SHARE ROW EXCLUSIVE MODE;

CREATE TEMP TABLE v5_148_machine_permissions (
    code varchar(255) PRIMARY KEY,
    permission_scope varchar(32) NOT NULL,
    grant_classification varchar(32) NOT NULL
) ON COMMIT DROP;

INSERT INTO v5_148_machine_permissions (code, permission_scope, grant_classification) VALUES
    ('machine.ai.outbox.monitor', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.ai.verification.read', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.conversation.archive', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.data_policy.manage', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.document.delete', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.document.purge.read', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.evaluation.read', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.evaluation.run', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.job.cancel', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.job.execute', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.job.manage', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.job.monitor', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.job.replay.admin', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.job.retry', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.knowledge.publish', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.knowledge.review', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.legal.approve', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.legal.create', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.legal.index.release', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.legal.relations.manage', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.legal.retract', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.legal.update', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.membership.read', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.model.activate', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.model.approve', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.model.compare', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.model.evaluate', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.model.fine_tune', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.model.import', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.model.manage', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.model.quantize', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.model.read', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.model.rollback', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.operations.observe', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.rule.approve', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.rule.create', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.rule.manage', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.rule.read', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.rule.update', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.runtime.gpu.quota.manage', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.runtime.gpu.read', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.runtime.maintenance.manage', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.runtime.read', 'SYSTEM', 'SYSTEM_ONLY'),
    ('machine.ai.request.cancel', 'MERCHANT', 'REDELEGABLE'),
    ('machine.ai.request.create', 'MERCHANT', 'REDELEGABLE'),
    ('machine.ai.request.read', 'MERCHANT', 'REDELEGABLE'),
    ('machine.ai.result.read', 'MERCHANT', 'REDELEGABLE'),
    ('machine.availability.read', 'MERCHANT', 'REDELEGABLE'),
    ('machine.conversation.create', 'MERCHANT', 'REDELEGABLE'),
    ('machine.conversation.message.create', 'MERCHANT', 'REDELEGABLE'),
    ('machine.conversation.read', 'MERCHANT', 'REDELEGABLE'),
    ('machine.conversation.use', 'MERCHANT', 'REDELEGABLE'),
    ('machine.document.create', 'MERCHANT', 'REDELEGABLE'),
    ('machine.document.download', 'MERCHANT', 'REDELEGABLE'),
    ('machine.document.read', 'MERCHANT', 'REDELEGABLE'),
    ('machine.document.update', 'MERCHANT', 'REDELEGABLE'),
    ('machine.document.use', 'MERCHANT', 'REDELEGABLE'),
    ('machine.legal.search', 'MERCHANT', 'REDELEGABLE'),
    ('machine.ai.request.execute', 'SYSTEM', 'SERVICE_ONLY'),
    ('machine.ai.result.publish', 'SYSTEM', 'SERVICE_ONLY'),
    ('machine.membership.reconcile', 'SYSTEM', 'SERVICE_ONLY'),
    ('machine.worker.claim', 'SYSTEM', 'SERVICE_ONLY'),
    ('machine.worker.heartbeat', 'SYSTEM', 'SERVICE_ONLY'),
    ('machine.worker.result', 'SYSTEM', 'SERVICE_ONLY');

-- Tạo mã canonical còn thiếu (DB lệch seed), giữ nguyên resource/action của
-- mã đã tồn tại. Action suy từ đoạn cuối của code khớp seed V5_21/V5_119.
INSERT INTO authorization_schema.permissions
    (permission_id, code, resource, action, service_code, description, status,
     permission_scope, delegable, grant_classification, created_at, updated_at)
SELECT 'v5-148-' || lower(replace(code, '.', '-')),
       code,
       CASE WHEN code = 'machine.data_policy.manage'
            THEN 'MACHINE_DATA_POLICY' ELSE 'MACHINE' END,
       upper(substring(code FROM '[^.]+$')),
       'POSADVANCE',
       CASE WHEN code = 'machine.data_policy.manage'
            THEN 'Quản trị chính sách dữ liệu AI' ELSE code END,
       'ACTIVE', permission_scope, grant_classification = 'REDELEGABLE',
       grant_classification, now(), now()
FROM v5_148_machine_permissions
ON CONFLICT (code) DO NOTHING;

-- Chuẩn hóa metadata canonical và kích hoạt lại mã đã bị tắt/lệch phân loại.
UPDATE authorization_schema.permissions p
SET status = 'ACTIVE',
    permission_scope = expected.permission_scope,
    grant_classification = expected.grant_classification,
    updated_at = now()
FROM v5_148_machine_permissions expected
WHERE p.code = expected.code
  AND (p.status IS DISTINCT FROM 'ACTIVE'
       OR p.permission_scope IS DISTINCT FROM expected.permission_scope
       OR p.grant_classification IS DISTINCT FROM expected.grant_classification);

-- Cấp + kích hoạt lại toàn bộ 64 mã cho đúng một role SYSTEM_ADMIN canonical.
INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_148_SEED'
FROM authorization_schema.business_roles r
JOIN v5_148_machine_permissions expected ON true
JOIN authorization_schema.permissions p ON p.code = expected.code
WHERE r.code = 'SYSTEM_ADMIN' AND r.merchant_id IS NULL
  AND r.role_scope = 'SYSTEM' AND r.owner_scope = 'SYSTEM' AND r.owner_id IS NULL
  AND r.status = 'ACTIVE'
ON CONFLICT (role_id, permission_id) DO UPDATE SET active = true;

DO $$
DECLARE
    role_count integer;
    granted_count integer;
    missing_codes text;
BEGIN
    SELECT count(*) INTO role_count
    FROM authorization_schema.business_roles
    WHERE code = 'SYSTEM_ADMIN' AND merchant_id IS NULL
      AND role_scope = 'SYSTEM' AND owner_scope = 'SYSTEM' AND owner_id IS NULL
      AND status = 'ACTIVE';
    IF role_count <> 1 THEN
        RAISE EXCEPTION 'V5_148 expected exactly one canonical SYSTEM_ADMIN role, found %', role_count;
    END IF;

    SELECT count(DISTINCT p.code),
           string_agg(expected.code, ', ' ORDER BY expected.code)
             FILTER (WHERE a.role_permission_id IS NULL OR NOT a.active
                        OR p.status IS DISTINCT FROM 'ACTIVE')
      INTO granted_count, missing_codes
    FROM v5_148_machine_permissions expected
    LEFT JOIN authorization_schema.permissions p ON p.code = expected.code
    LEFT JOIN authorization_schema.business_roles r
      ON r.code = 'SYSTEM_ADMIN' AND r.merchant_id IS NULL
     AND r.role_scope = 'SYSTEM' AND r.owner_scope = 'SYSTEM' AND r.owner_id IS NULL
     AND r.status = 'ACTIVE'
    LEFT JOIN authorization_schema.role_permissions_assignment a
      ON a.role_id = r.role_id AND a.permission_id = p.permission_id;

    IF missing_codes IS NOT NULL THEN
        RAISE EXCEPTION 'V5_148 SYSTEM_ADMIN missing active machine grants: %', missing_codes;
    END IF;
    IF granted_count <> 64 THEN
        RAISE EXCEPTION 'V5_148 SYSTEM_ADMIN machine grant count %, expected 64', granted_count;
    END IF;
END $$;
