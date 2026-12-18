/**
 * Đăng xuất OIDC đầy đủ của System Portal: POST form tới Gateway
 * /api/v1/auth/logout kèm CSRF token từ cookie XSRF-TOKEN (cùng cơ chế
 * Merchant Portal). Gateway dùng OidcClientInitiatedServerLogoutSuccessHandler
 * nên phiên BFF và SSO Keycloak cùng kết thúc, không kẹt vòng lặp
 * đăng nhập lại bằng SSO còn sống. Trả false khi không có CSRF token
 * (chưa có phiên BFF) để caller giữ nguyên trang thay vì redirect vòng lặp.
 */
export function submitOidcLogout(doc: Document = document): boolean {
  const match = doc.cookie.match(new RegExp('(^| )XSRF-TOKEN=([^;]+)'));
  const csrfToken = match ? decodeURIComponent(match[2]) : '';
  if (!csrfToken) return false;

  const form = doc.createElement('form');
  form.method = 'POST';
  form.action = '/api/v1/auth/logout';
  form.style.display = 'none';

  const csrfInput = doc.createElement('input');
  csrfInput.type = 'hidden';
  csrfInput.name = '_csrf';
  csrfInput.value = csrfToken;

  form.appendChild(csrfInput);
  doc.body.appendChild(form);
  form.submit();
  return true;
}
