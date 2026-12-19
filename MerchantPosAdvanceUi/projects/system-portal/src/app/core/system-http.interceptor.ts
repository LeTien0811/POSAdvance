import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { catchError, throwError } from 'rxjs';
import { redirectToGatewayLogin, shouldRedirectToGatewayLogin } from './gateway-login';

/**
 * HTTP infrastructure của System Portal, theo cùng cơ chế BFF cookie
 * session của Merchant Portal: gửi cookie phiên, không lưu access/refresh
 * token trong localStorage, không gắn tenant header của Merchant.
 * Mọi request khai báo miền thành viên SYSTEM qua X-Membership-Domain để
 * Backend phân giải SystemMembership (CurrentActorContextProviderImpl);
 * thiếu header này Backend mặc định miền MERCHANT và actor hệ thống bị
 * từ chối USER_CONTEXT_NOT_FOUND. Header chỉ là lựa chọn miền, Backend
 * vẫn xác minh SystemMembership ACTIVE + Keycloak Role "System".
 * Khi BFF trả 401 kèm login URL Keycloak của Portal này thì chuyển hướng
 * đăng nhập; Backend vẫn là nơi cấp quyền cuối cùng.
 */
export const systemHttpInterceptor: HttpInterceptorFn = (req, next) => {
  const cloned = req.clone({
    withCredentials: true,
    headers: req.headers
      .set('X-Requested-With', 'XMLHttpRequest')
      .set('X-Membership-Domain', 'SYSTEM'),
  });
  return next(cloned).pipe(
    catchError((error: HttpErrorResponse) => {
      // Phiên hết hạn: điều hướng top-level qua Gateway để đăng nhập.
      // Không phụ thuộc header X-Auth-Login-Url còn nguyên qua proxy và
      // tuyệt đối không gọi Keycloak bằng XHR (sẽ bị CORS chặn).
      if (shouldRedirectToGatewayLogin(error, req.url)) {
        redirectToGatewayLogin();
      }
      return throwError(() => error);
    }),
  );
};
