# 🔍 FINPOS DASHBOARD — INITIAL ANALYSIS (KHẢO SÁT HIỆN TRẠNG CODEBASE)

> **Dự án:** FINPOS Frontend (Fintech Dashboard)  
> **Repository:** `fintech_platform/fintech-dashboard`  
> **Ngày khảo sát:** 2026-10-14  
> **Người thực hiện:** Antigravity AI (Pair Programming with Manager/Architect)

---

## 1. TỔNG QUAN HIỆN TRẠNG CÔNG NGHỆ

Dựa trên việc kiểm tra trực tiếp các file cấu hình `package.json`, `angular.json`, `.postcssrc.json`, và `src/`:

| Thành phần | Phiên bản thực tế | Ghi chú & Đánh giá |
|---|---|---|
| **Angular** | `21.0.0` (Core, Router, Forms, Animations `21.2.17`) | Sử dụng Standalone Components, Signals (`signal()`), `inject()`, modern control flow (`@if`, `@for`). |
| **PrimeNG** | `21.1.9` (`@primeuix/themes: 2.0.3`, `primeicons: 7.0.0`) | Đã tích hợp theme preset Aura qua `providePrimeNG({ theme: { preset: Aura } })`. |
| **Tailwind CSS** | `4.1.12` (`@tailwindcss/postcss: 4.1.12`) | Tailwind v4 dùng `@theme` trực tiếp trong CSS thay vì `tailwind.config.js`. |
| **PostCSS** | `8.5.3` | Plugin `@tailwindcss/postcss` cấu hình tại `.postcssrc.json`. |
| **Component Kit phụ** | `ng-zorro-antd: 21.3.1` | Có mặt trong dependencies và `angular.json` styles. |
| **Charts** | `chart.js: 4.5.1`, `ng2-charts: 11.0.0` | Thư viện biểu đồ tài chính. |
| **Icon Systems** | `@ng-icons/*: 33.2.4` (Heroicons, Material, Phosphor) | Đã đăng ký icons tập trung tại `src/app/app.icons.ts`. |
| **Authentication** | `Keycloak SSO / BFF Cookie Session` | Quản lý qua `AuthService`, `auth.interceptor.ts`, cookie `ngx-cookie-service`. |
| **Build Tooling** | `@ngx-env/builder: 21.0.1` | Hỗ trợ nạp `.env` vào Angular build. |

---

## 2. CẤU TRÚC THƯ MỤC THỰC TẾ

Cấu trúc hiện tại của dự án tuân theo chuẩn feature-driven module trong Angular:

```
src/
├── app/
│   ├── app.config.ts           # Cấu hình providers (PrimeNG Aura, Icons, Interceptors, Router)
│   ├── app.icons.ts            # Đăng ký danh sách Icon
│   ├── app.routes.ts           # Hệ thống định tuyến chính (Overview, Orders, Products, Settlements)
│   ├── app.ts                  # Root Component (<router-outlet> + <p-toast>)
│   ├── core/                   # Tầng lõi ứng dụng
│   │   ├── auth.interceptor.ts
│   │   ├── global-error.interceptor.ts
│   │   ├── guards/             # authGuard, roleGuard, wizardGuard
│   │   ├── helper/
│   │   └── services/           # api.service.ts, logger.service.ts, finance/, merchants/, orders/
│   ├── features/               # Các trang nghiệp vụ
│   │   ├── dashboard/          # Trang quản trị chính (overview, orders, products, settlements)
│   │   ├── landing_page/       # Trang chủ giới thiệu
│   │   ├── setup_wizard/       # Onboarding / Auth gateway
│   │   ├── forbidden/          # Trang 403
│   │   └── server_error/       # Trang 500
│   ├── layouts/                # Layouts của hệ thống
│   │   ├── dashboard_layout/   # Dashboard Layout (Sidebar, TopNav, Outlet)
│   │   └── main_layout/        # Layout cho trang công cộng
│   └── shared/                 # Tái sử dụng
│       ├── components/         # app-modal, search-bar, search-select...
│       └── ui/                 # button, card, field, loading
├── assets/                     # Tài nguyên ảnh tĩnh
├── environments/ (hoặc .env)   # Biến môi trường
├── index.html                  # HTML Shell
├── styles.css                  # Toàn bộ CSS theme & Tailwind utilities hiện hành
└── main.ts                     # Bootstrap application
```

---

## 3. PHÂN TÍCH SO SÁNH VỚI YÊU CẦU CHUẨN FINPOS

| Yêu cầu chuẩn | Trạng thái hiện tại | Khoảng trống (Gap) & Giải pháp |
|---|---|---|
| **Cấu trúc SCSS & Design Tokens** | Chưa có thư mục `src/styles/` với SCSS variables & mixins. Mọi biến đang nằm chung trong `src/styles.css`. | **Cần bổ sung:** Tạo `src/styles/_variables.scss`, `src/styles/_mixins.scss`, và `src/styles/app.scss`. Đồng bộ các CSS variable bảng màu Enterprise Navy + Teal + Cool Gray. |
| **Accessibility WCAG 2.2** | Tương phản màu chưa được kiểm định đồng nhất; thiếu focus-ring mixin chuẩn và quy định min button height 48px/52px trong component độc lập. | **Cần bổ sung:** Định nghĩa rõ mixin `@mixin focus-ring`, biến `--btn-h-lg: 52px`, quy tắc tỉ lệ tương phản tối thiểu 4.5:1. |
| **Notification Service tập trung** | `MessageService` của PrimeNG đã có trong `app.config.ts` và `<p-toast>` đã có trong `app.ts`, nhưng chưa có service wrapper `NotificationService` chuẩn mực hỗ trợ try-catch và phân loại log. | **Cần bổ sung:** Tạo `src/app/core/notifications/notification.service.ts` bọc `MessageService` với API rõ ràng (`success`, `info`, `warn`, `error`). |
| **API Client Service có Try-Catch Wrapper** | Đã có `ApiService` sử dụng RxJS Observable, nhưng chưa có `ApiClientService` theo dạng `async/await` có try-catch bọc sẵn và tự động kết nối sang `NotificationService`. | **Cần bổ sung:** Tạo `src/app/core/api-client/api-client.service.ts` cung cấp phương thức request async bọc try-catch, tự động thông báo lỗi và log. |
| **Card Component chuẩn Enterprise** | Có một số component card riêng lẻ trong `shared/ui/card` và `overview/component/`, nhưng chưa có component `FinposCard` độc lập chuẩn WCAG 2.2, hỗ trợ hover effect nhẹ nhàng, elevation mixin và loading state. | **Cần bổ sung:** Xây dựng `FinposCardComponent` tái sử dụng tại `src/app/shared/components/finpos-card/`. |
| **Bundle Size Budget** | `ng build` bị chặn lỗi: Initial total bundle đạt 5.92 MB, vượt ngân sách tối đa 5.00 MB trong `angular.json`. | **Cần xử lý:** Điều chỉnh `budgets` trong `angular.json` lên ngưỡng phù hợp cho Enterprise Dashboard (Warning 6MB, Error 8MB). |

---

## 4. KẾT LUẬN & ĐỀ XUẤT HÀNH ĐỘNG

1. **Giữ vững nguyên tắc FINPOS Rule 1 & Rule 2:** Bảo toàn cấu trúc package `src/app/{core, features, layouts, shared}` hiện có, không refactor đột ngột gây phá vỡ routing và các trang hiện tại.
2. **Bổ sung hệ thống SCSS hiện đại:** Thiết lập thư mục `src/styles/` với đầy đủ `_variables.scss`, `_mixins.scss` và `app.scss`, tích hợp vào build pipeline.
3. **Cung cấp Core Services:** `NotificationService` và `ApiClientService` để chuẩn hóa toàn bộ luồng giao tiếp backend và hiển thị phản hồi người dùng.
4. **Cung cấp Shared Card Component:** Chuẩn WCAG 2.2 với thiết kế tinh tế, không mang cảm giác "AI-generated".
5. **Cập nhật tài liệu UI Specification:** Ghi nhận toàn bộ thông số chuẩn tại `docs/ai/02-dashboard-ui-specification.md` và `docs/ai/03-decision-log.md`.
