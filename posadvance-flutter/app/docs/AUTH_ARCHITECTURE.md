# Kiến trúc Authentication — Flutter Merchant + Gateway BFF

## Hiện trạng Gateway (đọc từ 02-Gateway.zip, SecurityConfig.java)
- Spring Cloud Gateway + WebFlux Security, `oauth2Login` tới Keycloak tại
  `/oauth2/authorization/keycloak`; token giữ phía server (BFF),
  client chỉ có session cookie.
- CSRF: `CookieServerCsrfTokenRepository.withHttpOnlyFalse()`, header-only
  handler -> client gửi `X-XSRF-TOKEN` lấy từ cookie `XSRF-TOKEN`.
- Logout: `POST /api/v1/auth/logout`, OIDC logout, post-logout redirect theo
  origin web (`app.web-url`) hoặc mobile (`app.mobile-url`).
- Redirect sau login chỉ chấp nhận origin thuộc web/mobile đã cấu hình
  (Referer/Origin), mặc định về web `/dashboard`.
- Mọi exchange còn lại yêu cầu authenticated; `/api/v1/public/**` permitAll;
  internal/actuator bị deny.

## Luồng mobile đề xuất (system browser, không WebView nhúng)
1. App mở Chrome Custom Tab / ASWebAuthenticationSession
   (`flutter_web_auth_2`) tới
   `{gateway}/oauth2/authorization/keycloak?mobile_callback=posadvance://auth/callback&state=<random>`.
2. Người dùng đăng nhập Keycloak trong system browser.
3. Gateway hoàn tất OAuth2, tạo session BFF, redirect về
   `posadvance://auth/callback?code=<one-time>&state=<random>`.
4. App kiểm tra `state`, rồi đổi one-time code lấy session cookie qua
   ApiClient (contract A1), lưu cookie vào secure storage.
5. Mọi API sau đó qua ApiClient kèm session cookie + `X-XSRF-TOKEN`.
6. 401/403 -> xoá phiên local, đưa về màn hình đăng nhập.
7. Đăng xuất: `POST /api/v1/auth/logout` (kèm CSRF), xoá cookie local.

App không nhận, không lưu access token/refresh token/mật khẩu.
Không hardcode quyền: feature hiển thị theo View/Action Backend cấp.

## Điểm cần Gateway xác nhận (chưa tự suy diễn)
- Gateway hiện redirect theo origin http(s) web/mobile, chưa có custom
  scheme callback cho native app. Cần bổ sung/xác nhận contract A1 trong
  API_CONTRACTS_NEEDED.md (one-time code exchange hoặc App Link https
  đã verify + endpoint đổi session). Đây là thay đổi phía Gateway do
  Owner/Backend quyết định; app đã chuẩn bị sẵn phía client.
- `app.mobile-url` hiện dùng cho mục đích gì (mobile web?) và giá trị
  theo môi trường.
- Cookie session: tên, SameSite, Secure, thời hạn, cơ chế refresh/renew.
