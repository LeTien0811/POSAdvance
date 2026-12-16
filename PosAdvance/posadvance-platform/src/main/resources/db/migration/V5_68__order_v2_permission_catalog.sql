-- ORD-PKG-01: Bổ sung quyền xác nhận thanh toán đơn hàng vào permission catalogue (forward-only, idempotent).
-- Không tự cấp quyền cho các role hiện hữu (tránh tự động nới quyền Store-wide / Own-Order ngoài phê duyệt Owner).

UPDATE authorization_schema.permissions
SET permission_scope = 'STORE',
    updated_at = now()
WHERE code = 'ORDER_PAYMENT_CONFIRM'
  AND permission_scope IS NULL;

INSERT INTO authorization_schema.permissions (
    permission_id,
    code,
    resource,
    action,
    description,
    service_code,
    permission_scope,
    status,
    created_at,
    updated_at
)
VALUES (
    'contract-order_payment_confirm_own',
    'ORDER_PAYMENT_CONFIRM_OWN',
    'ORDER',
    'PAYMENT_CONFIRM_OWN',
    'ORDER_PAYMENT_CONFIRM_OWN',
    'POSADVANCE',
    'STORE',
    'ACTIVE',
    now(),
    now()
)
ON CONFLICT (code) DO UPDATE
SET permission_scope = COALESCE(authorization_schema.permissions.permission_scope, 'STORE'),
    status = 'ACTIVE',
    updated_at = now();
