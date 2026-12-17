# POS Advance — System Portal

Ứng dụng Angular độc lập cho System Administrator/System Member, nằm trong
cùng workspace với Merchant Portal, dùng chung `@pos-advance/shared`,
global stylesheet (`src/styles.css`, `src/styles/app.scss`) và PrimeNG Aura.

## Build / serve / test (khi được Owner cấp phép thực thi)

```bash
npm run serve:system    # dev server cổng 4201, proxy src/proxy.conf.json của Portal
npm run build:system    # dist/system-portal
npm run test:system
```

## Cấu hình môi trường (build-time, ngx-env)

- `NG_APP_BACKEND_URL`: Java Backend/Gateway (ví dụ local `http://localhost:8080`).
- `NG_APP_KEYCLOAK_URL`: Keycloak (ví dụ local `http://localhost:8081`).
- `NG_APP_MACHINE_SERVICE_URL`: route Gateway tới Machine Service; để trống
  thì khu vực Machine Service hiển thị `BLOCKED_BACKEND_ENDPOINT`.

## Authentication / Authorization

Đề xuất Keycloak client riêng cho System Portal (ví dụ `pos-advance-system-portal`)
cùng realm với Merchant Portal, redirect URI riêng theo domain triển khai,
audience và Gateway routing tách theo Portal. Không sửa realm/môi trường đang
vận hành từ source này. Phiên dùng BFF cookie như Merchant Portal, không lưu
token trong localStorage, không dùng chung quyền mặc định giữa hai Portal;
Backend Authorization quyết định quyền từng API.

## Deploy

Triển khai tĩnh độc lập thư mục `dist/system-portal/browser` sau reverse proxy
riêng; API quản trị hệ thống chỉ nằm trong bundle này, không vào Merchant Portal.


## System employee provisioning (existing contract)

Initial bootstrap is deliberately CLI-only (SystemBootstrapCliRunner); do not implement a browser bootstrap endpoint. On the isolated QA environment, first confirm the current runtime configuration, existing Flyway history and required SYSTEM_ADMIN/SYSTEM_AUDITOR roles. The authorized infrastructure operator can run the packaged Core application with the same approved QA configuration, non-web mode and these additional arguments:
    
    --spring.main.web-application-type=none
    --posadvance.system-bootstrap.enabled=true
    --posadvance.system-bootstrap.cli-action=status
    --posadvance.system-bootstrap.cli-exit=true

Startup itself is not a read-only guarantee if Flyway is enabled. Do not run against an unknown database or let a status invocation apply unreviewed migrations. For an already migrated QA schema, disable Flyway for the status invocation explicitly. Inspect slot state, active membership counts and role readiness. A closed slot must not be reopened.

For an OPEN slot, the existing verify and claim commands require slot, target-user-id, operator (mandatory for claim), approver-public-key-file, approval-file and activation-file under posadvance.system-bootstrap.*. Use actual Owner-approved Ed25519 evidence bound to the exact realm, subject, slot, operator and validity window, plus live Keycloak activation evidence. Do not generate substitute approval or upload private keys/credentials. Verify before claim; claim is a one-time authorized mutation. Reviewer identity must differ from the initial Admin. Runtime execution is NOT_RUN at this source change.

After bootstrap, sign into System Portal with the authorized System account. The System Members page uses the actual admin context endpoint and guarded membership list/create/status/roles endpoints. Creation links a pre-existing Keycloak UUID; it does not create an IAM account or assign any role. Role operations require the separate System Role administration action and remain subject to server authorization. Use a separate test identity with approved realm roles and verify login and intended/denied operations in QA. No role-catalogue or per-membership-role list is invented. If a permission/role seed is absent, stop and reconcile the deployment seed; do not bypass the checks.

Acceptance: build both portals, run SystemMembersApi tests and ViewActionCatalogueCanonicalTest, verify 401/403, stale revision, self/last-admin restrictions, role grant/revoke and separate test user login. No release acceptance is implied.
