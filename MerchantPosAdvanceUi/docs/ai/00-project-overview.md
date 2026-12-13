# 🌊 FINPOS DASHBOARD : PROJECT OVERVIEW & ARCHITECTURE RECONCILIATION

> **Sản phẩm:** FINPOS (Financial POS System) | **Nền tảng / Dự án:** FINADVANCE (POS Advance Fintech Platform)  
> **Tên đề tài chính thức:** Giải pháp chuyển đổi số nghiệp vụ bán hàng và tự động hóa tổng hợp dữ liệu phục vụ kê khai thuế cho doanh nghiệp vừa và nhỏ  
> **Phân hệ:** Frontend Fintech Dashboard (`fintech_platform/fintech-dashboard`)  
> **Thời điểm lập:** Năm tài chính 2026 (Tuân thủ Thông tư 99/2025/TT-BTC & Chuẩn mực Kế toán VAS)  
> **Trạng thái tài liệu:** `VERIFIED` từ source code thực tế và tài liệu kiến trúc dự án.  

---

## 1. MỤC TIÊU & PHẠM VI NGHIỆP VỤ

### 1.1. Sứ mệnh cốt lõi

FINPOS Dashboard không phải là một giao diện POS bán lẻ đơn giản, mà là **Phân hệ Giao diện Quản trị Tập trung của Hệ điều hành Tài chính (Financial OS)** dành cho Doanh nghiệp Vừa và Nhỏ (SMEs) và Hộ kinh doanh cá thể tại Việt Nam.

Hệ thống giải quyết 3 bài toán trọng tâm:

1. **Minh bạch dòng tiền & Doanh thu:** Tự động đối soát giữa doanh thu bán hàng thực tế tại quầy/sàn TMĐT với dòng tiền ngân hàng (VietQR, PayOS) và biến động số dư sổ quỹ.
2. **Chuẩn bị dữ liệu phục vụ Kê khai Thuế (`[PROPOSED]` Căn cứ pháp lý tham chiếu):**
   - Hỗ trợ số hóa chứng từ bán hàng, phân loại doanh thu chịu thuế và chuẩn bị bảng kê phục vụ kê khai thuế.
   - **Căn cứ pháp lý tham chiếu (cần thẩm định bởi chuyên gia kế toán/thuế):**
     - *Chế độ kế toán doanh nghiệp:* Tham chiếu **Thông tư 99/2025/TT-BTC** (hướng dẫn chế độ kế toán doanh nghiệp, hiệu lực từ ngày 01/01/2026).
     - *Chế độ kế toán hộ kinh doanh & cá nhân kinh doanh:* Tham chiếu **Thông tư 88/2021/TT-BTC** (chế độ kế toán cho hộ kinh doanh, không áp dụng đồng nhất với doanh nghiệp).
     - *Hóa đơn & chứng từ:* Tham chiếu **Nghị định 123/2020/NĐ-CP** và văn bản sửa đổi bổ sung **Nghị định 70/2025/NĐ-CP** (hiệu lực từ ngày 01/06/2025).
     - *Chính sách thuế suất GTGT:* Chính sách giảm thuế GTGT 8% theo **Nghị quyết 204/2025/QH15** (áp dụng từ 01/07/2025 đến hết 31/12/2026) chỉ áp dụng cho một số nhóm hàng hóa, dịch vụ đủ điều kiện và có danh mục loại trừ cụ thể. Các mức thuế `0%, 5%, 8%, 10%` chỉ là ví dụ tham chiếu minh họa, không phải quy tắc cố định cho mọi giao dịch.
   - *Lưu ý quan trọng:* Không tuyên bố phần mềm tự động tuân thủ hoàn toàn pháp luật khi chưa có quy trình kiểm thử và xác nhận mapping nghiệp vụ từ bộ phận kế toán/thuế.
3. **Phân quyền người dùng & Ranh giới an toàn:**
   - Các vai trò đã kiểm chứng trong cấu hình routing frontend (`[VERIFIED]`): `ROLE_MERCHANT_OWNER`, `MERCHANT`, `ADMIN`.
   - Các vai trò nghiệp vụ khác (`[PROPOSED]`): Thu ngân (`CASHIER`), Nhân viên (`STAFF`), Kế toán (`ACCOUNTANT`) hiện chưa có route guard mapping hay claim mapping riêng trong codebase frontend.
   - **Ranh giới an toàn:** Phân quyền UI Guard chỉ là lớp hỗ trợ điều hướng trải nghiệm; ranh giới an toàn tối cao bảo vệ dữ liệu và multi-tenant bắt buộc do Backend API Gateway và BFF thực thi (`Backend Enforced`).

### 1.2. Phân loại trạng thái hệ thống

- `[VERIFIED]`: Đã được kiểm chứng trực tiếp từ mã nguồn, build config hoặc tài liệu đã được duyệt.
- `[PROPOSED]`: Đang ở mức đề xuất kiến trúc hoặc prototype, cần Backend team xác nhận.
- `[UNKNOWN]`: Chưa đủ bằng chứng từ source code hoặc tài liệu để kết luận.

---

## 2. CÔNG NGHỆ & PHIÊN BẢN THỰC TẾ `[VERIFIED]`

Kiểm chứng trực tiếp từ `package.json`, `angular.json`, `.postcssrc.json`:

| Thành phần                    | Phiên bản thực tế                                   | Trạng thái | Ghi chú & Đánh giá                                                                                                                          |
| ------------------------------- | ------------------------------------------------------- | ------------ | ----------------------------------------------------------------------------------------------------------------------------------------------- |
| **Angular Core / Router** | `21.0.0` (Animations `21.2.17`)                     | `VERIFIED` | 100% Standalone Components, Signals, Modern Control Flow (`@if`, `@for`).                                                                   |
| **PrimeNG**               | `21.1.9` (`@primeuix/themes: 2.0.3`)                | `VERIFIED` | Preset theme **Aura** được nạp qua `providePrimeNG` tại `app.config.ts`. Dùng `DatePickerModule` (`primeng/datepicker`).    |
| **PrimeIcons**            | `7.0.0`                                               | `VERIFIED` | Nạp qua `primeicons/primeicons.css` tại `styles.css`.                                                                                     |
| **Tailwind CSS**          | `4.1.12` (`@tailwindcss/postcss: 4.1.12`)           | `VERIFIED` | Tailwind v4 dùng `@theme` trong CSS/SCSS; PostCSS plugin tại `.postcssrc.json`.                                                           |
| **Ng-Zorro-Antd**         | `21.3.1`                                              | `VERIFIED` | Có stylesheet trong `angular.json` styles; một số component card phụ dùng `NzCardModule`.                                              |
| **Charts**                | `chart.js: 4.5.1`, `ng2-charts: 11.0.0`             | `VERIFIED` | Thư viện vẽ biểu đồ tài chính.                                                                                                          |
| **Icon System**           | `@ng-icons/*: 33.2.4` (Heroicons, Material, Phosphor) | `VERIFIED` | Đăng ký icons tập trung tại `src/app/app.icons.ts`.                                                                                      |
| **Authentication**        | `Keycloak OIDC / BFF Cookie Session`                  | `VERIFIED` | Quản lý phiên qua cookie `ngx-cookie-service` và `AuthService` với session verification lúc khởi động (`provideAppInitializer`). |
| **Build Builder**         | `@ngx-env/builder: 21.0.1`                            | `VERIFIED` | Nạp `.env` vào Angular build pipeline (`NG_APP_BACKEND_URL`, `NG_APP_KEYCLOAK_URL`).                                                    |
| **Testing Engine**        | `Vitest 4.0.8`, `jsdom 28.0.0`                      | `VERIFIED` | Script `npm test` gọi `ng test` qua builder `@ngx-env/builder:unit-test`.                                                                |

---

## 3. CẤU TRÚC THƯ MỤC & VAI TRÒ TỪNG KHU VỰC `[VERIFIED]`

```
src/
├── app/
│   ├── app.config.ts              # [VERIFIED] Khởi tạo App providers: Aura theme, Router, HttpClient, Keycloak session
│   ├── app.icons.ts               # [VERIFIED] Đăng ký danh sách Icon dùng chung
│   ├── app.routes.ts              # [VERIFIED] Hệ thống định tuyến chính của Dashboard
│   ├── app.ts                     # [VERIFIED] Root component (<router-outlet> + <p-toast>)
│   ├── core/                      # [VERIFIED] Tầng Core logic & infrastructure
│   │   ├── auth.interceptor.ts    # [VERIFIED] HTTP Interceptor đính kèm credentials
│   │   ├── global-error.interceptor.ts # [VERIFIED] Bắt lỗi HTTP toàn cục
│   │   ├── guards/                # [VERIFIED] authGuard, roleGuard, wizardGuard
│   │   ├── notifications/         # [VERIFIED] NotificationService bọc PrimeNG MessageService
│   │   ├── api-client/            # [VERIFIED] ApiClientService bọc async/await có opt-in toast
│   │   └── services/              # [VERIFIED]
│   │       ├── systems/           # [VERIFIED] api.service.ts (Data layer chuẩn), logger.service.ts, cookies.service.ts
│   │       ├── merchants/         # [VERIFIED] auth.service.ts, wizard services
│   │       ├── finance/           # [VERIFIED] bank-pos, cashflow, ledger, payos-config
│   │       ├── orders/            # [VERIFIED] Order business services
│   │       └── products/          # [VERIFIED] Product & Catalog services
│   ├── features/                  # [VERIFIED] Các màn hình chức năng nghiệp vụ
│   │   ├── dashboard/pages/       # [VERIFIED]
│   │   │   ├── overview/          # [VERIFIED] Trang tổng quan: Balance Card, Credit Card, Budget Card, Recent Tx
│   │   │   ├── products/          # [VERIFIED] Product List, Inventory, Categories, Pricing Hub, Import Reports
│   │   │   ├── orders/            # [VERIFIED] Order List, Order Create, Order Cancel
│   │   │   ├── transactions/      # [VERIFIED] Lịch sử giao dịch POS
│   │   │   ├── settlements/       # [VERIFIED] Money Overview, PayOS Config, Bank POS, Ledger History
│   │   │   └── merchant_settings/ # [VERIFIED] Cài đặt hồ sơ doanh nghiệp
│   │   ├── landing_page/          # [VERIFIED] Trang chủ công khai
│   │   ├── setup_wizard/          # [VERIFIED] Quy trình KYC / Onboarding doanh nghiệp ban đầu
│   │   ├── forbidden/             # [VERIFIED] Màn hình 403 Forbidden
│   │   └── server_error/          # [VERIFIED] Màn hình 500 Server Error
│   ├── layouts/                   # [VERIFIED]
│   │   ├── dashboard_layout/      # [VERIFIED] Dashboard Shell (Sidebar thu gọn linh hoạt, TopNav)
│   │   └── main_layout/           # [VERIFIED] Public Layout
│   └── shared/                    # [VERIFIED]
│       ├── components/            # [VERIFIED] finpos-card (WCAG 2.2), modal, search-bar
│       └── ui/                    # [VERIFIED] button, card, loading, field
├── styles/                        # [VERIFIED] SCSS Design System & Tokens
│   ├── _variables.scss            # [VERIFIED] Tokens chuẩn: Navy, Teal, Cool Gray, Typography
│   ├── _mixins.scss               # [VERIFIED] Mixins: card-shadow, focus-ring, card-hover, skeleton-shimmer
│   └── app.scss                   # [VERIFIED] SCSS Entrypoint & PrimeNG Toast override
├── assets/                        # [VERIFIED] Ảnh tĩnh, logo
├── styles.css                     # [VERIFIED] Tailwind v4 entrypoint & CSS variables
└── main.ts                        # [VERIFIED] Điểm khởi động ứng dụng
```

---

## 4. ROUTING, PHÂN QUYỀN & BẢO MẬT `[VERIFIED]`

### 4.1. Bản đồ Định tuyến chính (`src/app/app.routes.ts`)

1. `/` : Public Landing Page (`MainLayout` $\to$ `MainLanding`).
2. `/auth-gateway` : Onboarding Setup Wizard (`SetupWizardPage`, bảo vệ bởi `wizardGuard`).
3. `/forbidden` : Màn hình thông báo không đủ quyền (`Forbidden`).
4. `/server-error` : Màn hình thông báo mất kết nối Backend (`ServerErrorComponent`).
5. `/dashboard` : Phân hệ quản trị chính (`DashBoardayout`, bảo vệ bởi `authGuard`):
   - `/dashboard/overview` : Tổng quan tài chính & số dư.
   - `/dashboard/products/*` : Quản lý sản phẩm, tồn kho, danh mục, bảng giá, báo cáo nhập.
   - `/dashboard/orders/*` : Danh sách đơn hàng, tạo đơn hàng, hủy đơn hàng.
   - `/dashboard/transactions` : Lịch sử giao dịch POS.
   - `/dashboard/settlements/*` : Đối soát dòng tiền, cấu hình PayOS, Bank POS, Sổ cái kế toán.
   - `/dashboard/merchant_settings` : Hồ sơ doanh nghiệp.

### 4.2. Bảo mật & Xác thực Frontend

- **Session Lifecycle:** Ứng dụng xác minh session với Keycloak qua `authService.verifySession()` ngay lúc khởi động (`provideAppInitializer`).
- **Phân quyền vai trò (Role Guard):**
  - Vai trò đã kiểm chứng trong `src/app/app.routes.ts` (`[VERIFIED]`):
    - `ROLE_MERCHANT_OWNER` & `ADMIN`: Xem toàn bộ số liệu doanh thu, đối soát ngân hàng, cài đặt merchant và cấu hình phân hệ.
    - `MERCHANT`: Truy cập các phân hệ nghiệp vụ theo danh mục được cấp phép.
  - Vai trò nghiệp vụ chuyên biệt (`[PROPOSED]` / `[UNKNOWN]`):
    - `STAFF` (Nhân viên), `CASHIER` (Thu ngân), `ACCOUNTANT` (Kế toán): Chưa có cấu hình `expectedRoles` hay claim mapping độc lập trong routing frontend hiện tại.
- **Ranh giới an toàn:** Phân quyền UI Guard chỉ là lớp hỗ trợ điều hướng UX ở client; ranh giới an toàn tối cao bảo vệ dữ liệu và multi-tenant bắt buộc do Backend API Gateway và BFF thực thi (`Backend Enforced Multi-tenant Isolation`).

---

## 5. NGUỒN CHUẨN DESIGN TOKENS & WCAG 2.2 `[VERIFIED]`

### 5.1. Cơ chế Single Source of Truth (SSOT)

Hệ thống sử dụng một chuỗi nạp stylesheet nhất quán:

1. `src/styles/_variables.scss` (`VERIFIED`): Là **Gốc sở hữu dữ liệu** (Source of Truth) cho toàn bộ mã màu, kích thước, độ đổ bóng và font chữ.
2. `src/styles.css` (`VERIFIED`): Chứa `@theme` của Tailwind CSS v4, ánh xạ đồng bộ các biến CSS từ `_variables.scss` thành các utility classes Tailwind.
3. `src/styles/app.scss` (`VERIFIED`): Nạp `_variables.scss` và `_mixins.scss`, cung cấp keyframes và override giao diện PrimeNG (Toast, Skeleton).
4. `angular.json` (`VERIFIED`): Đăng ký nạp đồng thời `styles.css` và `src/styles/app.scss`.

### 5.2. Bảng đo lường Tương phản Thực tế (Luminance Contrast Ratios)

*Tính toán chính xác bằng công thức relative luminance của WCAG 2.2:*

| Nhóm màu                  | Biến CSS                    | Mã Hex     | Tương phản trên Trắng (`#FFFFFF`) | Tương phản trên Nền App (`#F8FAFC`) | Kết luận WCAG 2.2 & Ràng buộc                                                                                         |
| --------------------------- | ---------------------------- | ----------- | ---------------------------------------- | ------------------------------------------ | ------------------------------------------------------------------------------------------------------------------------- |
| **Primary Navy**      | `--color-primary-300`      | `#17324D` | **13.13:1**                        | **12.55:1**                          | Đạt chuẩn AAA (Văn bản chính, CTA)                                                                                  |
| **Secondary Teal**    | `--color-secondary-200`    | `#0F766E` | **5.47:1**                         | **5.23:1**                           | Đạt chuẩn AA (Liên kết, badge thu)                                                                                   |
| **Neutral Surface**   | `--color-greyScale-0`      | `#FFFFFF` | **1:1**                            | -                                          | Nền Card, Modal, Dropdown                                                                                                |
| **Neutral Canvas**    | `--color-greyScale-25`     | `#F8FAFC` | **1.05:1**                         | -                                          | Nền trang tổng quan App Background                                                                                      |
| **Neutral Muted**     | `--color-greyScale-50`     | `#F1F5F9` | **1.15:1**                         | -                                          | Nền hàng bảng xen kẽ, search box                                                                                      |
| **Neutral Divider**   | `--color-greyScale-100`    | `#E2E8F0` | **1.30:1**                         | **1.24:1**                           | Viền ngăn cách Card, divider (**CẤM làm viền duy nhất của input** vì không đạt WCAG 1.4.11 $\ge 3:1$) |
| **Neutral Border**    | `--color-greyScale-200`    | `#CBD5E1` | **1.63:1**                         | **1.56:1**                           | Viền Card phụ, icon trang trí                                                                                          |
| **Neutral Disabled**  | `--color-greyScale-300`    | `#94A3B8` | **2.56:1**                         | **2.45:1**                           | **CẤM DÙNG CHO CHỮ/PLACEHOLDER**; chỉ dùng cho viền mờ/icon disabled                                         |
| **Neutral Sub/Place** | `--color-greyScale-400`    | `#64748B` | **4.76:1**                         | **4.55:1**                           | Đạt chuẩn AA cho chữ thường $\ge 4.5:1$ (Text phụ, timestamp, placeholder chuẩn AA)                             |
| **Neutral Label**     | `--color-greyScale-500`    | `#475569` | **7.58:1**                         | **7.25:1**                           | Đạt chuẩn AAA (Label form, metadata quan trọng)                                                                       |
| **Neutral Body**      | `--color-greyScale-600`    | `#334155` | **10.35:1**                        | **9.90:1**                           | Đạt chuẩn AAA (Text nội dung chính, viền input đạt WCAG 1.4.11 $\ge 3:1$)                                       |
| **Neutral Heading**   | `--color-greyScale-700`    | `#1E293B` | **14.63:1**                        | **13.98:1**                          | Đạt chuẩn AAA (Tiêu đề phụ H2/H3, menu active)                                                                     |
| **Neutral Display**   | `--color-greyScale-800`    | `#0F172A` | **17.85:1**                        | **17.06:1**                          | Đạt chuẩn AAA (Tiêu đề chính H1, số tiền nổi bật)                                                              |
| **Neutral Accent**    | `--color-greyScale-900`    | `#020617` | **20.35:1**                        | **19.45:1**                          | Đạt chuẩn AAA (Điểm nhấn siêu tương phản)                                                                       |
| **Alert Success**     | `--color-alertSuccess-200` | `#15803D` | **5.02:1**                         | **4.79:1**                           | Đạt chuẩn AA                                                                                                           |
| **Alert Warning**     | `--color-alertWarning-200` | `#B45309` | **5.02:1**                         | **4.80:1**                           | Đạt chuẩn AA                                                                                                           |
| **Alert Error**       | `--color-alertError-200`   | `#B91C1C` | **6.47:1**                         | **6.18:1**                           | Đạt chuẩn AA                                                                                                           |
| **Alert Info**        | `--color-alertInfo-200`    | `#1D4ED8` | **6.55:1**                         | **6.26:1**                           | Đạt chuẩn AA                                                                                                           |

---

## 6. QUY TẮC DỮ LIỆU TÀI CHÍNH & TIỀN TỆ

1. **Quy ước biểu diễn tiền:**
   - Phía Backend Java sử dụng `BigDecimal`.
   - Phía Frontend: Với tiền tệ VND (đơn vị số nguyên), bắt buộc kiểm tra `Number.isSafeInteger(val)` ($|val| < 2^{53} - 1$). Nếu tiền tệ có số lẻ thập phân hoặc micro-units, API truyền chuỗi (`string`) để tránh sai số dấu phẩy động IEEE-754.
   - **CẤM:** Không tự ý tính tổng tài chính (`totalAmount`) hay thuế VAT bằng phép cộng dồn số thực (`reduce` hoặc `+`) trên frontend. Toàn bộ số liệu tổng hợp bắt buộc lấy từ Backend theo API contract.
   - **Định dạng:** Luôn sử dụng class `tabular-nums font-mono` và hiển thị đầy đủ đơn vị tiền tệ (`1.500.000 ₫` hoặc `1.500.000 VND`), không viết tắt tùy tiện thành `1.5M` trên màn hình đối soát.
2. **Typed Mock Fixtures (`PROPOSED`):**
   - Khi API Backend chưa chốt tại `docs/ai/API_CONTRACT.md`, dữ liệu prototype phải được đặt tách biệt trong thư mục mock (ví dụ: `src/app/core/services/finance/mocks/*.fixtures.ts`).
   - Cấm gọi hoặc import mock data trong các production service.

---

## 7. SCRIPTS & LỆNH THỰC TẾ TRONG DỰ ÁN `[VERIFIED]`

Từ `package.json`:

- **Chạy môi trường phát triển:**
  ```bash
  npm start
  # Thực thi: set NODE_OPTIONS=--max_old_space_size=2048&& ng serve
  ```
- **Biên dịch sản phẩm (Production Build):**
  ```bash
  npm run build
  # Thực thi: set NODE_OPTIONS=--max_old_space_size=4096&& ng build
  ```
- **Chế độ theo dõi biên dịch:**
  ```bash
  npm run watch
  # Thực thi: ng build --watch --configuration development
  ```
- **Chạy kiểm thử đơn vị:**
  ```bash
  npm test
  # Thực thi: ng test (gọi Vitest qua @ngx-env/builder:unit-test)
  ```

---

## 8. TÀI LIỆU QUAN TRỌNG CẦN ĐỌC TRƯỚC MỖI TÁC VỤ

Mọi tác vụ thuộc phân hệ này bắt buộc phải thực hiện quy trình **Preflight Reading** theo quy định tại `.agents/rules/FINPOS-mandatory-reading.md`:

1. `docs/ai/00-project-overview.md` (Tài liệu này)
2. `docs/ai/02-dashboard-ui-specification.md` (Đặc tả thiết kế UI & Tokens)
3. `docs/ai/03-decision-log.md` (Nhật ký các quyết định kiến trúc ADR)
4. `docs/ai/API_CONTRACT.md` (Hợp đồng API)
5. `.agents/rules/FINPOS-ui-clean-architecture.md` (Quy tắc UI Clean Architecture & Phân tách trách nhiệm)
6. 4 Project-Scoped Skills trong `.agents/skills/` (`finpos-dashboard-design`, `finpos-angular-primeng21`, `finpos-financial-dashboard-ux`, `finpos-dashboard-visual-qa`)
7. Kiểm tra trực tiếp source code thực tế liên quan đến task.

---

## 9. CÁC HẠNG MỤC CHƯA TRIỂN KHAI HOẶC CHƯA THỂ XÁC MINH

1. **`API_CONTRACT.md` (`UNKNOWN`):** Hợp đồng API giữa Frontend và Backend hiện tại đang ở trạng thái sơ thảo (*Chưa thống nhất*). Mọi endpoint trong code mẫu đều là minh họa.
2. **Vitest Runner (`UNKNOWN`):** Script `npm test` hiện tại chạy Vitest ở chế độ tương tác (watch mode); builder `@ngx-env/builder:unit-test` đang ở mức thử nghiệm và cần cấu hình cờ thích hợp khi chạy CI không có giao diện.
3. **Webfonts Offline (`UNKNOWN`):** Các font `Inter`, `Cormorant Infant`, `Prata` hiện tham chiếu qua CSS font-family; nếu máy phát triển không có internet và chưa cài font cục bộ, hệ thống sẽ tự động fallback sang system fonts.
