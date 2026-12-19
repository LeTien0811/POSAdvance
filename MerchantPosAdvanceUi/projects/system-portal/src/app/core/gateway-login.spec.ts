import {
  GATEWAY_LOGIN_PATH,
  redirectToGatewayLogin,
  shouldRedirectToGatewayLogin,
} from './gateway-login';

/** Đăng nhập phải là điều hướng top-level qua Gateway, không XHR sang Keycloak. */
describe('gateway-login', () => {
  it('chỉ 401 mới chuyển đăng nhập, 403/500/status 0 thì không', () => {
    expect(shouldRedirectToGatewayLogin({ status: 401 })).toBe(true);
    expect(shouldRedirectToGatewayLogin({ status: 403 })).toBe(false);
    expect(shouldRedirectToGatewayLogin({ status: 500 })).toBe(false);
    expect(shouldRedirectToGatewayLogin({ status: 0 })).toBe(false);
  });

  it('probe /authorization/views 401 không redirect (guard xử lý, tránh vòng lặp reload)', () => {
    expect(shouldRedirectToGatewayLogin(
      { status: 401 }, '/api/v1/authorization/views')).toBe(false);
    expect(shouldRedirectToGatewayLogin(
      { status: 401 }, '/api/v1/system/members')).toBe(true);
  });

  it('điều hướng top-level tới /oauth2/authorization/keycloak của Gateway', () => {
    const assigned: string[] = [];
    redirectToGatewayLogin({ assign: (url: string) => assigned.push(url) });
    expect(assigned).toEqual([GATEWAY_LOGIN_PATH]);
    expect(GATEWAY_LOGIN_PATH).toBe('/oauth2/authorization/keycloak');
  });
});
