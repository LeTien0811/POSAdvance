import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { catchError, throwError } from 'rxjs';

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
      if (error.status === 401) {
        const loginPath = error.headers.get('X-Auth-Login-Url');
        if (loginPath === '/oauth2/authorization/keycloak') {
          window.location.assign(loginPath);
        }
      }
      return throwError(() => error);
    }),
  );
};
