-- V5_140: Media Dot 2 Commit 1a — bang media_asset (so dang ky anh
-- san pham), seed PRODUCT_MANAGE + SYSTEM_PRODUCT_READ/MANAGE va grant.
--
-- Nen da re-verify: nhanh muse/system-roles-catalogue @ 305ca0d
-- (Phase 1 Category, migration max V5_139) nen so trong ke tiep la
-- V5_140. PRODUCT_MANAGE / SYSTEM_PRODUCT_* chua ton tai truoc
-- migration nay; PRODUCT_READ da co (MERCHANT/REDELEGABLE) va khong
-- doi scope o day. Legacy PRODUCT_MANAGEMENT/PRODUCT_CREATE/
-- PRODUCT_UPDATE giu song song qua UAT.
--
-- Module media so huu schema media_schema (quy uoc schema theo module
-- nhu category_schema V5_137). merchant_id la tham chieu mem, khong
-- FK xuyen module. Chua co endpoint upload o commit nay (Commit 1b).

SET LOCAL lock_timeout = '5s';

CREATE SCHEMA IF NOT EXISTS media_schema;

CREATE TABLE media_schema.media_asset (
    id varchar(255) PRIMARY KEY,
    -- Sinh ngay tai TX1 truoc khi goi provider:
    -- posadvance/system/products/{uuid} hoac
    -- posadvance/merchants/{merchantId}/products/{uuid}; bat bien.
    public_id varchar(512) NOT NULL,
    domain varchar(16) NOT NULL
        CHECK (domain IN ('SYSTEM', 'MERCHANT')),
    merchant_id varchar(255),
    actor_membership_id varchar(255) NOT NULL,
    idempotency_key varchar(128),
    -- SHA-256 hex cua noi dung file; chong dung lai key cho file khac.
    request_fingerprint char(64) NOT NULL,
    status varchar(16) NOT NULL
        CHECK (status IN ('UPLOADING', 'UNATTACHED', 'ATTACHED', 'FAILED')),
    secure_url varchar(1024),
    mime_type varchar(64) NOT NULL,
    byte_size bigint NOT NULL CHECK (byte_size > 0),
    width integer NOT NULL CHECK (width > 0),
    height integer NOT NULL CHECK (height > 0),
    attached_entity_type varchar(64),
    attached_entity_id varchar(255),
    attached_at timestamptz,
    -- Token cua lan thu dang giu dong; TX2 chi cap nhat khi khop token.
    claim_token varchar(255) NOT NULL,
    attempt_count integer NOT NULL DEFAULT 1 CHECK (attempt_count >= 1),
    last_attempt_at timestamptz NOT NULL,
    failure_code varchar(64),
    correlation_id varchar(255) NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    CONSTRAINT ck_media_asset_domain_merchant CHECK (
        (domain = 'SYSTEM' AND merchant_id IS NULL)
        OR (domain = 'MERCHANT' AND merchant_id IS NOT NULL)),
    CONSTRAINT ck_media_asset_secure_url CHECK (
        status NOT IN ('UNATTACHED', 'ATTACHED') OR secure_url IS NOT NULL),
    CONSTRAINT ck_media_asset_attached CHECK (
        (status = 'ATTACHED'
            AND attached_entity_type IS NOT NULL
            AND attached_entity_id IS NOT NULL)
        OR (status <> 'ATTACHED'
            AND attached_entity_type IS NULL
            AND attached_entity_id IS NULL))
);

CREATE UNIQUE INDEX uk_media_asset_public_id
    ON media_schema.media_asset (public_id);

-- Partial unique idempotency: key null khong chan nhau; dong FAILED
-- giai phong key cho retry; UPLOADING/UNATTACHED/ATTACHED giu key
-- duy nhat trong pham vi mien + Merchant + actor.
CREATE UNIQUE INDEX uk_media_asset_idempotency
    ON media_schema.media_asset
        (domain, coalesce(merchant_id, '__SYSTEM__'),
         actor_membership_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL AND status <> 'FAILED';

CREATE INDEX idx_media_asset_merchant_quota
    ON media_schema.media_asset (domain, merchant_id, status, created_at DESC);
CREATE INDEX idx_media_asset_actor_rate
    ON media_schema.media_asset (actor_membership_id, last_attempt_at DESC);
CREATE INDEX idx_media_asset_status_updated
    ON media_schema.media_asset (status, updated_at);
CREATE INDEX idx_media_asset_attached_entity
    ON media_schema.media_asset (attached_entity_type, attached_entity_id);

LOCK TABLE authorization_schema.business_roles,
           authorization_schema.permissions,
           authorization_schema.role_permissions_assignment
IN SHARE ROW EXCLUSIVE MODE;

-- Seed quyen chuan Dot 2 (Owner chot 2026-12-19 muc 9 giao viec).
INSERT INTO authorization_schema.permissions
    (permission_id, code, resource, action, service_code, description, status,
     permission_scope, delegable, grant_classification, created_at, updated_at)
VALUES
 ('v5-140-product-manage','PRODUCT_MANAGE','PRODUCT','MANAGE','POSADVANCE',
  'Quản lý sản phẩm của doanh nghiệp','ACTIVE','MERCHANT',true,'REDELEGABLE',now(),now()),
 ('v5-140-system-product-read','SYSTEM_PRODUCT_READ','SYSTEM_PRODUCT','READ','POSADVANCE',
  'Xem sản phẩm mẫu hệ thống','ACTIVE','SYSTEM',false,'SYSTEM_ONLY',now(),now()),
 ('v5-140-system-product-manage','SYSTEM_PRODUCT_MANAGE','SYSTEM_PRODUCT','MANAGE','POSADVANCE',
  'Quản lý sản phẩm mẫu hệ thống','ACTIVE','SYSTEM',false,'SYSTEM_ONLY',now(),now())
ON CONFLICT (code) DO NOTHING;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM (VALUES ('PRODUCT_MANAGE','MERCHANT','REDELEGABLE'),
                     ('SYSTEM_PRODUCT_READ','SYSTEM','SYSTEM_ONLY'),
                     ('SYSTEM_PRODUCT_MANAGE','SYSTEM','SYSTEM_ONLY'))
             AS expected(code, permission_scope, grant_classification)
        LEFT JOIN authorization_schema.permissions p ON p.code = expected.code
        WHERE p.permission_id IS NULL
           OR p.status IS DISTINCT FROM 'ACTIVE'
           OR p.permission_scope IS DISTINCT FROM expected.permission_scope
           OR p.grant_classification IS DISTINCT FROM expected.grant_classification
    ) THEN
        RAISE EXCEPTION 'V5_140 media product permission metadata conflict';
    END IF;
    -- PRODUCT_READ la cap READ cua PRODUCT_MANAGE (EffectivePermissions
    -- mo rong MANAGE -> READ); chi assert ton tai ACTIVE, khong doi scope.
    IF NOT EXISTS (
        SELECT 1 FROM authorization_schema.permissions
        WHERE code = 'PRODUCT_READ' AND status = 'ACTIVE'
    ) THEN
        RAISE EXCEPTION 'V5_140 PRODUCT_READ missing or inactive';
    END IF;
END $$;

-- Grant: SYSTEM_ADMIN nhan cap SYSTEM; GROUP_OWNER + V2_MERCHANT_OWNER
-- (template onboarding Merchant doc lap, gan truc tiep khi onboarding)
-- nhan PRODUCT_MANAGE nen Merchant moi co quyen ngay tu onboarding.
-- Kich hoat lai link da co (bai hoc V5_125) va assert ACTIVE.
INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_140_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.code IN ('SYSTEM_PRODUCT_READ', 'SYSTEM_PRODUCT_MANAGE')
 AND p.permission_scope = 'SYSTEM' AND p.status = 'ACTIVE'
WHERE r.code = 'SYSTEM_ADMIN' AND r.merchant_id IS NULL
  AND r.role_scope = 'SYSTEM' AND r.owner_scope = 'SYSTEM'
  AND r.owner_id IS NULL AND r.status = 'ACTIVE'
  AND r.is_system_role = true
ON CONFLICT (role_id, permission_id) DO UPDATE SET active = true;

INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_140_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.code = 'PRODUCT_MANAGE'
 AND p.permission_scope = 'MERCHANT' AND p.status = 'ACTIVE'
WHERE r.code IN ('GROUP_OWNER', 'V2_MERCHANT_OWNER') AND r.merchant_id IS NULL
  AND r.owner_scope = 'SYSTEM' AND r.owner_id IS NULL
  AND r.initial_role = true AND r.status = 'ACTIVE'
ON CONFLICT (role_id, permission_id) DO UPDATE SET active = true;

DO $$
BEGIN
    IF (SELECT count(*)
        FROM authorization_schema.business_roles r
        JOIN authorization_schema.permissions p
          ON p.code IN ('SYSTEM_PRODUCT_READ', 'SYSTEM_PRODUCT_MANAGE')
         AND p.permission_scope = 'SYSTEM' AND p.status = 'ACTIVE'
        JOIN authorization_schema.role_permissions_assignment a
          ON a.role_id = r.role_id AND a.permission_id = p.permission_id AND a.active = true
        WHERE r.code = 'SYSTEM_ADMIN' AND r.merchant_id IS NULL
          AND r.role_scope = 'SYSTEM' AND r.owner_scope = 'SYSTEM'
          AND r.owner_id IS NULL AND r.status = 'ACTIVE'
          AND r.is_system_role = true) <> 2
    THEN
        RAISE EXCEPTION 'V5_140 SYSTEM_ADMIN missing active SYSTEM_PRODUCT grants';
    END IF;

    IF (SELECT count(*)
        FROM authorization_schema.business_roles r
        JOIN authorization_schema.permissions p
          ON p.code = 'PRODUCT_MANAGE'
         AND p.permission_scope = 'MERCHANT' AND p.status = 'ACTIVE'
        JOIN authorization_schema.role_permissions_assignment a
          ON a.role_id = r.role_id AND a.permission_id = p.permission_id AND a.active = true
        WHERE r.code IN ('GROUP_OWNER', 'V2_MERCHANT_OWNER') AND r.merchant_id IS NULL
          AND r.owner_scope = 'SYSTEM' AND r.owner_id IS NULL
          AND r.initial_role = true AND r.status = 'ACTIVE') <> 2
    THEN
        RAISE EXCEPTION 'V5_140 Owner roles missing active PRODUCT_MANAGE grants';
    END IF;
END $$;
