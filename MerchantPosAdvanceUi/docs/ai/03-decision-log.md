# 📋 FINPOS DASHBOARD - DECISION LOG

> **Dự án:** FINPOS Frontend  
> **Trạng thái:** ACTIVE  
> **Người ghi:** Antigravity AI & Architecture Team

---

## Danh sách quyết định kiến trúc & kỹ thuật

### ADR-01: Giữ nguyên cấu trúc `src/app/` theo chuẩn FINPOS Coding Standards
- **Bối cảnh:** Yêu cầu sinh cấu trúc module rõ ràng cho Dashboard, nhưng dự án đã có sẵn cấu trúc Angular 21 Standalone hoàn chỉnh dưới `src/app/{core, features, layouts, shared}` với các routes đang hoạt động.
- **Quyết định:** Giữ nguyên và mở rộng trên nền cấu trúc `src/app/` hiện có (Rule 1 & Rule 2: không refactor hoặc thay đổi hàng loạt cấu trúc đang chạy tốt).
- **Hệ quả:** Đảm bảo 100% tính tương thích ngược, không gây đứt gãy routes, auth guards, interceptors hay các trang đã lập trình trước đó.

### ADR-02: Thiết lập hệ thống SCSS Tokens & Mixins song song với Tailwind CSS v4
- **Bối cảnh:** Dự án đang sử dụng Tailwind CSS v4 (`@tailwindcss/postcss`) cùng `src/styles.css`. Yêu cầu các file SCSS `_variables.scss`, `_mixins.scss` và `app.scss` để hỗ trợ SCSS mixin (`@mixin card-shadow`, `@mixin focus-ring`, etc.).
- **Quyết định:** Tạo thư mục `src/styles/` chứa `_variables.scss`, `_mixins.scss` và `app.scss`. Đăng ký `src/styles/app.scss` vào cấu hình build của `angular.json` bên cạnh `src/styles.css`.
- **Hệ quả:** Các component có thể dùng cả utility classes của Tailwind CSS v4 lẫn các mixin SCSS chuyên sâu (`@use 'src/styles/mixins' as *;`).

### ADR-03: Triển khai Centralized NotificationService bọc PrimeNG MessageService
- **Bối cảnh:** Cần một cơ chế hiển thị thông báo lỗi/thành công thống nhất cho toàn bộ tầng UI, đồng thời có thể dễ dàng gọi từ các thao tác người dùng.
- **Quyết định:** Xây dựng `NotificationService` tại `src/app/core/notifications/notification.service.ts` bọc `MessageService` của PrimeNG (vốn đã được đăng ký và gắn `<p-toast>` tại `App` root).
- **Hệ quả:** Toàn bộ ứng dụng có thể inject `NotificationService` với API ngắn gọn: `this.notification.success('Đã lưu dữ liệu')`, `this.notification.error('Lỗi kết nối')`.

### ADR-04: Đánh giá vị trí Data Service và cơ chế xử lý lỗi (ApiService vs ApiClientService)
- **Bối cảnh:** Đề xuất ban đầu muốn tạo `ApiClientService` tự động bắn Toast mỗi khi có lỗi HTTP. Tuy nhiên, điều này xung đột với Rule 1.3 của Coding Guidelines (Data layer service không được tự can thiệp UI) và gây lỗi hiển thị trùng lặp: vừa hiện banner lỗi tại Card vừa nảy Toast đỏ góc màn hình.
- **Quyết định:**
  1. `ApiService` hiện có (`src/app/core/services/systems/api.service.ts`) tiếp tục là Data Layer service chuẩn mực của dự án, trả về luồng `Observable`, chuyển hướng mạng status 0 sang `/server-error` và re-throw error mà không can thiệp Toast UI.
  2. Bổ sung `ApiClientService` như một wrapper bổ trợ cho các tác vụ cần cú pháp `async/await`, nhưng cơ chế Toast lỗi phải là **opt-in** (`showToastOnError: true`), mặc định không tự động bắn Toast để Smart Component toàn quyền quản lý Error State nội dòng.
- **Hệ quả:** Tách bạch triệt để trách nhiệm giữa Data layer và View layer; không che giấu lỗi và không gây trùng lặp thông báo trên giao diện.

### ADR-05: Tinh chỉnh Ngân sách Bundle (Budgets) trong `angular.json`
- **Bối cảnh:** Khi chạy `ng build`, Angular báo lỗi `bundle initial exceeded maximum budget` do dự án tích hợp đầy đủ PrimeNG, Ng-Zorro-Antd, Chart.js và các bộ Icon enterprise lớn.
- **Quyết định:** Nâng ngưỡng cảnh báo và lỗi trong `angular.json`: `maximumWarning: "6MB"`, `maximumError: "8MB"`.
- **Lưu ý quan trọng:** Việc nới ngưỡng budget chỉ là thiết lập công cụ build để đáp ứng quy mô hiện tại của các thư viện tích hợp, KHÔNG PHẢI là bằng chứng tối ưu hiệu năng. Tối ưu hiệu năng thực sự bắt buộc thông qua Lazy Loading (`loadComponent`), cô lập barrel imports và tree-shaking icons.

### ADR-06: Phát triển Reusable `FinposCardComponent` chuẩn WCAG 2.2
- **Bối cảnh:** Giao diện cần card dữ liệu tinh tế, không mang cảm giác "AI-generated", có hỗ trợ loading skeleton, độ tương phản cao, focus ring cho keyboard navigation và shadow mượt mà.
- **Quyết định:** Tạo `FinposCardComponent` trong `src/app/shared/components/finpos-card/`.
- **Hệ quả:** Cung cấp component dùng chung hoàn hảo cho toàn bộ các trang tổng quan, thống kê, tài chính và đơn hàng.

### ADR-07: Chuẩn hóa Ngôn ngữ Thiết kế Data-First & Kiến trúc Phân trang Backend cho PrimeNG `p-table`
- **Bối cảnh:** Giao diện trước đây có dấu hiệu "AI-generated" (màu sắc tương phản gắt, quá nhiều badge/pill/stat-pill, nhãn in hoa tracking-wide, viền đậm, nhiều card lồng nhau không cần thiết) và phân trang dữ liệu ở frontend bị cô lập, thiếu cơ chế lazy load đồng bộ với backend Spring Data API. Đồng thời xuất hiện hiện tượng nhiều thanh cuộn dọc (double scrollbar) do lồng `overflow-y-auto`.
- **Quyết định:**
  1. **Bảng màu Tinh tế & SSOT (Sage Forest):** Đồng bộ hóa palette sang Sage Forest (`#456A56`, `#365644`, `#EAF1EC`) và Neutrals (`#F7F8F6`, `#FFFFFF`, `#F1F3F0`, `#E3E7E2`, `#242A26`, `#606B63`, `#657067`). Cấm gradient trang trí, glassmorphism, và shadow đậm.
  2. **Bố cục Data-First:** Ưu tiên bảng dữ liệu, thanh tìm kiếm & bộ lọc, và dải tóm tắt chỉ số inline (`Tổng: X · Hoạt động: Y · Tạm ngưng: Z`) thay vì chia nhỏ thành các thẻ KPI card cồng kềnh. Loại bỏ hoàn toàn badge/pill/uppercase tracking trên tiêu đề và phiên bản.
  3. **Tối ưu Cuộn:** Giữ luồng cuộn dọc tự nhiên của trang; xóa bỏ các container `overflow-y-auto` lồng nhau. Chỉ cho phép cuộn ngang cục bộ trong container bảng dữ liệu.
  4. **Kiến trúc Phân trang Backend Tái sử dụng:** Tạo `src/app/core/models/pagination.model.ts` (`PageQuery`, `PageResult<T>`) và adapter `src/app/shared/utils/prime-table.adapter.ts`. Kết nối PrimeNG `<p-table>` với `[lazy]="true"` và `(onLazyLoad)="onLazyLoad($event)"`. Cấm dùng `.slice()` ở frontend khi truy vấn backend.
- **Hệ quả:** Giao diện chuyên nghiệp, gọn gàng, tôn trọng tính khả dụng cho doanh nghiệp vừa và nhỏ (SMEs); bảng dữ liệu truy vấn trực tiếp từ backend theo đúng tham số trang và sắp xếp; không còn xung đột thanh cuộn.

