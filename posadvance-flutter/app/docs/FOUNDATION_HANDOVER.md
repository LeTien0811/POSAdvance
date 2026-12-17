# Bàn giao Foundation — POSAdvance Merchant Flutter (13/12/2026)

## Đã hoàn thành
- Flutter project hoàn chỉnh (Android, org vn.posadvance,
  applicationId vn.posadvance.posadvance_merchant), Flutter 3.50.3.
- Design System đồng bộ website: token màu primary/teal, surface/text/border
  light+dark, typography Inter 32/24/20/16/14/12, radius card 12/btn 8
  trích từ src/styles.css của 01-UI-Design.zip.
- App Shell + bottom navigation (Tổng quan/POS/Đơn hàng/Kho/Thêm) + lưới
  module theo nhãn navigation web; hiển thị theo allowedFeatureIds Backend cấp.
- Shared Widgets: PosButton/Card/Badge/SearchField/SectionHeader/StatCard/
  EmptyState/ErrorState/AsyncBuilder.
- Màn hình: Login (system browser), Dashboard KPI + biểu đồ 7 ngày, POS
  (lưới sản phẩm + giỏ), Đơn hàng, Sản phẩm, Kho hàng, module placeholder
  trung thực cho phần chưa có contract.
- Centralized ApiClient: cookie session BFF, CSRF X-XSRF-TOKEN, timeout,
  lỗi chuẩn hoá, 401 callback. Chưa gắn endpoint nghiệp vụ nào.
- Auth architecture: flutter_web_auth_2 (Chrome Custom Tab /
  ASWebAuthenticationSession), callback posadvance://auth/callback đã khai
  báo trong AndroidManifest, kiểm tra state. Không WebView, không token
  trong app. Chi tiết docs/AUTH_ARCHITECTURE.md.
- Mock tách riêng lib/data/mock, chỉ bật POSADVANCE_MOCK=true ở dev/test,
  release ép tắt.

## Kiểm chứng thật trên VM
- flutter analyze: 0 error/warning; 16 info deprecation material.dart
  (Flutter 3.50 khuyến nghị material_ui, chưa đổi để tương thích rộng).
- flutter test: 18/18 PASS (unit: format tiền, auth callback, navigation
  theo quyền, ApiClient cookie/CSRF/401, mock repository; widget: login,
  dashboard, shell có/không quyền, button disabled; golden: stat card
  light, login dark).
- Android APK: CHƯA build được trên VM này. Nguyên nhân đã kiểm chứng:
  egress proxy yêu cầu ALPN trong TLS handshake, Java/Gradle không gửi
  ALPN nên tải Gradle distribution/dependency qua proxy bị treo/SSL error
  (cùng nguyên nhân Maven Central ở giai đoạn QA trước); RAM khả dụng
  ~0,4 GB khiến Gradle daemon bị kill. Đã cài sẵn Flutter SDK, Android SDK
  platform 36/build-tools 36 và Gradle 9.5.0 tại ~/tools để build lại khi
  mạng/RAM cho phép: flutter build apk --debug --dart-define=POSADVANCE_MOCK=true
  Không tuyên bố APK đã build.

## Cần cung cấp để tích hợp (docs/API_CONTRACTS_NEEDED.md)
Ưu tiên P0: A1 mobile callback + đổi one-time code lấy session BFF,
A2 /api/v1/me, A3 WorkingContext, A4 View/Action projection,
B1 Dashboard, C1-C4 POS/Order/Payment. Gateway hiện redirect theo origin
web/mobile http(s), chưa có custom-scheme callback cho native — cần
Backend/Gateway xác nhận contract A1, app không tự suy diễn.
