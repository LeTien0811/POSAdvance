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
