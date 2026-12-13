# 🌊 FINPOS DASHBOARD (FRONTEND SYSTEM)

> **Dự án:** POS Advance : Hệ điều hành Quản trị Bán hàng & Tài chính (Financial OS)
> **Phân hệ:** Fintech Dashboard (Giao diện Quản trị tập trung)
> **Công nghệ:** Angular 21 + PrimeNG 21 + Tailwind CSS 4 + SCSS
> **Tiêu chuẩn:** Enterprise UX/UI, WCAG 2.2 Accessibility, Multi-tenant Isolation

---

## 1. CÔNG NGHỆ CHÍNH

- **Framework:** Angular 21 (Standalone Components, Signals, Modern Control Flow `@if/@for`)
- **UI Component Kit:** PrimeNG 21 (`@primeuix/themes: Aura Preset`, `primeicons`)
- **Styling & Design System:** Tailwind CSS v4 (`@tailwindcss/postcss`) kết hợp hệ thống SCSS Tokens (`_variables.scss`, `_mixins.scss`, `app.scss`)
- **Biểu đồ & Thống kê:** Chart.js 4 & ng2-charts
- **Icon Systems:** `@ng-icons/*` (Phosphor, Heroicons, Material)
- **Xác thực & Bảo mật:** Keycloak SSO, BFF Cookie Session, Auth Interceptor, Role Guards

---

## 2. CẤU TRÚC THƯ MỤC DỰ ÁN

```bash
src/
├── app/
│   ├── app.config.ts           # Cấu hình Providers toàn cục (PrimeNG Aura, Router, HttpClient)
│   ├── app.icons.ts            # Đăng ký hệ thống Icons
│   ├── app.routes.ts           # Quản lý Routing theo module nghiệp vụ
│   ├── app.ts                  # Root Component (<router-outlet> + <p-toast>)
│   ├── core/                   # Tầng Core Services & Tiện ích dùng chung
│   │   ├── api-client/         # HTTP Client với Try-Catch Wrapper & Notification tự động
│   │   ├── notifications/      # Centralized Notification Service (bọc PrimeNG MessageService)
│   │   ├── guards/             # Auth Guard, Role Guard, Onboarding Guard
│   │   ├── services/           # Nghiệp vụ backend (Finance, Orders, Products, Systems)
│   │   └── auth.interceptor.ts # Tự động đính kèm credentials / refresh session
│   ├── features/               # Các Feature Modules của hệ thống
│   │   ├── dashboard/          # Quản trị (Overview, Orders, Products, Settlements, Settings)
│   │   ├── landing_page/       # Trang chủ giới thiệu
│   │   ├── setup_wizard/       # Quy trình Onboarding doanh nghiệp
│   │   ├── forbidden/          # Trang 403 Forbidden
│   │   └── server_error/       # Trang 500 Server Error
│   ├── layouts/                # Layouts của hệ thống
│   │   ├── dashboard_layout/   # Enterprise Dashboard Layout (Collapsible Sidebar, TopNav)
│   │   └── main_layout/        # Public Landing Layout
│   └── shared/                 # Thành phần dùng chung (Shared Components & UI)
│       ├── components/
│       │   └── finpos-card/    # Card chuẩn WCAG 2.2 với Skeleton loading & Hover elevation
│       └── ui/                 # Buttons, Inputs, Modals
├── styles/                     # Hệ thống SCSS Global Theme
│   ├── _variables.scss         # Design tokens: Navy, Teal, Cool Gray, Typography, Touch Targets
│   ├── _mixins.scss            # Mixins tái sử dụng: card-shadow, focus-ring, btn-press, shimmer
│   └── app.scss                # SCSS Entrypoint & PrimeNG Theme Overrides
├── assets/                     # Ảnh, logo tĩnh
├── environments/ (hoặc .env)   # Cấu hình biến môi trường
├── index.html                  # HTML App Shell
└── main.ts                     # Điểm khởi động ứng dụng Angular
```

---

## 3. THIẾT KẾ & TIÊU CHUẨN TRUY CẬP (WCAG 2.2)

### Bảng màu Enterprise:
- **Primary (Enterprise Navy):** `--color-primary-300: #17324D`
- **Secondary (Deep Teal):** `--color-secondary-200: #0F766E`
- **Neutral (Cool Gray):** `--color-greyScale-25: #F8FAFC` (App background), `--color-greyScale-900: #020617` (High contrast text)
- **Accessibility:**
  - Tỉ lệ tương phản văn bản đạt tối thiểu **4.5:1** (đạt tiêu chuẩn WCAG AA).
  - Chiều cao nút bấm chính đạt **52px**, nút phụ tối thiểu **48px**.
  - Visible Focus Ring trên mọi interactive element phục vụ điều hướng bằng phím Tab.

---

## 4. HƯỚNG DẪN KHỞI CHẠY & KIỂM THỬ

### 4.1. Cấu hình môi trường (`.env`)
Tạo hoặc kiểm tra file `.env` tại thư mục gốc:
```env
NG_APP_BACKEND_URL=http://localhost:8080
NG_APP_KEYCLOAK_URL=http://localhost:8081
```

### 4.2. Cài đặt thư viện
```bash
npm install
```

### 4.3. Chạy môi trường phát triển (Dev Server)
```bash
npm start
# Hoặc: ng serve
```
Mặc định ứng dụng chạy tại: `http://localhost:4200/`.

### 4.4. Kiểm thử (Unit Tests)
```bash
npm test
```

### 4.5. Đóng gói sản phẩm (Production Build)
```bash
npm run build
```
Bản build tối ưu hóa sẽ được tạo tại thư mục `dist/fintech-dashboard/browser/`.

---

## 5. TÀI LIỆU KIẾN TRÚC & QUY CÁCH PHÁT TRIỂN

- [01-initial-analysis.md](./docs/ai/01-initial-analysis.md): Phân tích hiện trạng công nghệ và khoảng trống cần hoàn thiện.
- [02-dashboard-ui-specification.md](./docs/ai/02-dashboard-ui-specification.md): Đặc tả chi tiết UI, bảng màu, tokens và prompt chuẩn cho Dashboard.
- [03-decision-log.md](./docs/ai/03-decision-log.md): Nhật ký các quyết định kiến trúc (ADR) và lý do kỹ thuật.
