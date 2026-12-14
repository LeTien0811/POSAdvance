import { SILENT_AUTH_CHECK } from './auth-http-context';
import { inject } from '@angular/core';
import { WorkspaceRequestContext } from './services/merchants/workspace-request-context.service';
import { HttpInterceptorFn, HttpErrorResponse } from '@angular/common/http';
import { throwError } from 'rxjs';
import { catchError, takeUntil } from 'rxjs/operators';

export const AuthInterceptor: HttpInterceptorFn = (req, next) => {
  const context = inject(WorkspaceRequestContext);
  let headers = req.headers.set('X-Requested-With', 'XMLHttpRequest');
  const cleanUrl = req.url.split('?')[0];
  const isGroupOrSessionUrl =
    cleanUrl === '/api/v1/me' ||
    cleanUrl === '/api/v1/memberships/workspaces/stores' ||
    req.url.includes('/memberships/me/session') ||
    req.url.includes('/merchants/onboarding') ||
    cleanUrl.startsWith('/api/v1/groups/');
  // Chỉ đính kèm bộ selector canonical khi request không tự ghi đè X-Merchant-Id (như directoryContext).
  if (
    context.merchantId() &&
    !headers.has('X-Merchant-Id') &&
    !isGroupOrSessionUrl
  ) {
    headers = headers.set('X-Merchant-Id', context.merchantId()!);
    if (context.membershipDomain() && !headers.has('X-Membership-Domain')) {
      headers = headers.set('X-Membership-Domain', context.membershipDomain()!);
    }
    if (context.membershipId() && !headers.has('X-Membership-Id')) {
      headers = headers.set('X-Membership-Id', context.membershipId()!);
    }
    if (context.storeId() && !headers.has('X-Store-Id')) {
      headers = headers.set('X-Store-Id', context.storeId()!);
    }
  }
  const cloned = req.clone({
    withCredentials: true,
    headers,
  });

  const response = next(cloned);
  const isAuthOrSessionUrl =
    isGroupOrSessionUrl || req.url.includes('/authorization/views');
  const isSilentCheck = req.context.get(SILENT_AUTH_CHECK);
  return (isAuthOrSessionUrl ? response : response.pipe(takeUntil(context.changed))).pipe(
    catchError((error: HttpErrorResponse) => {
      if (error.status === 401 && !isSilentCheck) {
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
