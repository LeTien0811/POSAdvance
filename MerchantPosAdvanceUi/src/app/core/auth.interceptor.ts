import { inject } from '@angular/core';
import { WorkspaceRequestContext } from './services/merchants/workspace-request-context.service';
import { HttpInterceptorFn, HttpErrorResponse } from '@angular/common/http';
import { throwError } from 'rxjs';
import { catchError, takeUntil } from 'rxjs/operators';

export const AuthInterceptor: HttpInterceptorFn = (req, next) => {
  const context = inject(WorkspaceRequestContext);
  let headers = req.headers.set('X-Requested-With', 'XMLHttpRequest');
  const isSessionUrl =
    req.url.split('?')[0] === '/api/v1/me' || req.url.includes('/memberships/me/session') || req.url.includes('/merchants/onboarding');
  if (
    context.merchantId() &&
    !headers.has('X-Merchant-Id') &&
    !isSessionUrl
  )
    headers = headers.set('X-Merchant-Id', context.merchantId()!);
  const cloned = req.clone({
    withCredentials: true,
    headers,
  });

  const response = next(cloned);
  // Session discovery and authorization context verification are independent of tenant workspace data.
  // Tenant data requests are cancelled on workspace change to avoid delivering stale data into the new context.
  const isAuthOrSessionUrl =
    isSessionUrl || req.url.includes('/authorization/context');
  return (isAuthOrSessionUrl ? response : response.pipe(takeUntil(context.changed))).pipe(
    catchError((error: HttpErrorResponse) => {
      if (error.status === 401) {
        const path = error.headers.get('X-Auth-Login-Url');
        // The BFF advertises a same-origin login endpoint served by the Angular proxy in development.
        if (path === '/oauth2/authorization/keycloak') {
          window.location.assign(path);
        }
      }
      return throwError(() => error);
    }),
  );
};
