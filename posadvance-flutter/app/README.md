# POSAdvance Merchant — Flutter Native (Foundation)

Ứng dụng Flutter cho người dùng Merchant Portal, đồng bộ Design System với
website POSAdvance (token màu/typography/radius light+dark trích từ
`src/styles.css` của web). Giai đoạn Foundation: App Shell, navigation,
shared widgets, Dashboard + màn hình nghiệp vụ, centralized API client,
authentication architecture qua system browser + Gateway BFF.
Chưa tích hợp API thật khi chưa có contract chính thức.

## Chạy bản demo mock (dev/test)
```bash
flutter pub get
flutter run --dart-define=POSADVANCE_MOCK=true
```
Mock tách riêng ở `lib/data/mock/`, chỉ bật bằng dart-define và bị ép tắt
ở release build.

## Chạy với Gateway thật (khi có contract)
```bash
flutter run --dart-define=POSADVANCE_GATEWAY_URL=https://<gateway>
```

## Kiểm thử
```bash
flutter analyze
flutter test
flutter test --update-goldens   # cập nhật golden khi đổi UI có chủ đích
flutter build apk --debug --dart-define=POSADVANCE_MOCK=true
```

## Cấu trúc
- `lib/core/theme` Design tokens + ThemeData light/dark.
- `lib/core/api` ApiClient tập trung (cookie BFF + CSRF + lỗi chuẩn).
- `lib/core/auth` System-browser auth, callback parse, session.
- `lib/shared/widgets` PosButton/Card/Badge/Search/StatCard/Empty/Error.
- `lib/features` shell, dashboard, pos, orders, products, inventory, menu, auth.
- `lib/data/mock` dữ liệu mock dev/test duy nhất.
- `docs/AUTH_ARCHITECTURE.md`, `docs/API_CONTRACTS_NEEDED.md`.
