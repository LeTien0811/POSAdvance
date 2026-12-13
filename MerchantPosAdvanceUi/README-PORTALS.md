# POS Advance — Hai Portal Frontend

Workspace Angular chứa hai ứng dụng độc lập và một thư viện dùng chung:

| Project | Đường dẫn | Đối tượng | Dev port |
|---|---|---|---|
| `merchant-portal` | `src/` (giữ nguyên vị trí) | Group/Merchant/Store Member | 4200 |
| `system-portal` | `projects/system-portal/` | System Administrator/Member | 4201 |
| `@pos-advance/shared` | `projects/pos-advance-shared/` | Thư viện dùng chung | — |

Merchant Portal là ứng dụng hiện tại (`fintech-dashboard` đổi tên project
thành `merchant-portal` trong `angular.json`, source không di chuyển).
Cả hai Portal dùng chung Design System: `src/styles.css`,
`src/styles/app.scss`, PrimeNG Aura, dark-mode selector `.dark`.

```bash
npm run serve:merchant && npm run build:merchant && npm run test:merchant
npm run serve:system   && npm run build:system   && npm run test:system
```

Chi tiết System Portal: `projects/system-portal/README.md`.
Đề xuất Keycloak client riêng từng Portal cùng realm, redirect URI riêng;
không sửa realm đang vận hành từ source. Backend Authorization là thẩm
quyền cuối, guard/navigation chỉ bảo vệ giao diện.
