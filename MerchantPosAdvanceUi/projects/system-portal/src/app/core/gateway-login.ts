/**
 * Đăng nhập System Portal luôn điều hướng top-level qua Gateway (BFF):
 * trình duyệt đi tới /oauth2/authorization/keycloak (proxy dev chuyển tới
 * Gateway), Gateway mới redirect sang Keycloak. Tuyệt đối không gọi
 * Keycloak auth endpoint bằng XHR/fetch: request cross-origin kèm header
 * tùy chỉnh sẽ phát sinh preflight OPTIONS và bị CORS chặn vì Keycloak
 * không cấp Access-Control-Allow-Origin cho Portal.
 */
export const GATEWAY_LOGIN_PATH = '/oauth2/authorization/keycloak';

/** Lỗi HTTP có phải phiên chưa xác thực cần đăng nhập lại qua Gateway không. */
export function shouldRedirectToGatewayLogin(
  error: { status?: number },
  requestUrl?: string,
): boolean {
  // Probe /authorization/views do guard xử lý (401 -> trang login-required
  // có nút đăng nhập thủ công). Interceptor cũng redirect ở đây sẽ tạo
  // vòng lặp reload: 401 -> Gateway/Keycloak SSO -> quay lại Portal ->
  // probe 401 tiếp nếu phiên vẫn chưa được Backend chấp nhận.
  if (requestUrl?.includes('/api/v1/authorization/views')) return false;
  return error?.status === 401;
}

let redirecting = false;

/** Điều hướng top-level tới cổng đăng nhập của Gateway. */
export function redirectToGatewayLogin(
  location: Pick<Location, 'assign'> | undefined =
    typeof window !== 'undefined' ? window.location : undefined,
): void {
  if (redirecting) return;
  redirecting = true;
  location?.assign(GATEWAY_LOGIN_PATH);
}
