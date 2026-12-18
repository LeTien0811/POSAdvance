import { SILENT_AUTH_CHECK, SKIP_WORKSPACE_CONTEXT, WORKSPACE_CONTEXT_TARGET } from './auth-http-context';
import { WorkspaceContextModalService } from './authorization/workspace-context-modal.service';
import { inject } from '@angular/core';
import { WorkspaceRequestContext } from './services/merchants/workspace-request-context.service';
import { HttpInterceptorFn, HttpErrorResponse } from '@angular/common/http';
import { throwError } from 'rxjs';
import { catchError, takeUntil } from 'rxjs/operators';

export const AuthInterceptor: HttpInterceptorFn = (req, next) => {
  const context = inject(WorkspaceRequestContext);
  const contextModal = inject(WorkspaceContextModalService);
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
    // Ngữ cảnh GROUP không gửi selector Merchant cũ: backend phải
    // phân giải actor Group thuần, không kéo Merchant con vào views.
    context.contextType() !== 'GROUP' &&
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
  // WC-03: header ngữ cảnh stateless theo tab, chỉ API nội bộ, chỉ khi đủ
  // type và id; lệnh reload modal bỏ qua, request kiểm chứng dùng đích riêng.
  const isInternalApi = req.url.startsWith('/api/') || req.url.includes('/api/v1/');
  if (isInternalApi && !req.context.get(SKIP_WORKSPACE_CONTEXT)) {
    const target = req.context.get(WORKSPACE_CONTEXT_TARGET);
    const type = target?.type ?? context.contextType();
    const id = target?.id ?? context.contextId();
    if (type && id) {
      headers = headers.set('X-Context-Type', type).set('X-Context-Id', id);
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
      // WC-03: ngữ cảnh bị thu hồi/không hợp lệ bật modal xác thực lại.
      // Request kiểm chứng đích (WORKSPACE_CONTEXT_TARGET) lỗi chỉ báo tại
      // bộ chuyển, không reset ngữ cảnh hiện tại đang hợp lệ.
      if (error.status === 403
          && !req.context.get(WORKSPACE_CONTEXT_TARGET)
          && !req.context.get(SKIP_WORKSPACE_CONTEXT)
          && (error.error?.status === 'WORKSPACE_CONTEXT_INVALID'
            || error.error?.status === 'WORKSPACE_CONTEXT_REVOKED')) {
        contextModal.open();
      }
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
