import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { MessageService } from 'primeng/api';
import { catchError, throwError } from 'rxjs';
import { SILENT_AUTH_CHECK } from './auth-http-context';

export const globalErrorInterceptor: HttpInterceptorFn = (req, next) => {
  const messageService = inject(MessageService);
  const isSilentCheck = req.context.get(SILENT_AUTH_CHECK);

  return next(req).pipe(
    catchError((error: HttpErrorResponse) => {
      // WC-03: lỗi ngữ cảnh đã có modal riêng, không bắn toast trùng.
      const isWorkspaceContextError = error.status === 403
        && (error.error?.status === 'WORKSPACE_CONTEXT_INVALID'
          || error.error?.status === 'WORKSPACE_CONTEXT_REVOKED');
      if (error.status !== 401 && !isSilentCheck && !isWorkspaceContextError) {
        let errorMsg = 'Có lỗi xảy ra trong quá trình xử lý.';

        // Bóc tách message từ Backend
        if (error.error && typeof error.error === 'object') {
          errorMsg = error.error.message || error.error.error || errorMsg;
        } else if (typeof error.error === 'string') {
          errorMsg = error.error;
        } else if (error.message) {
          errorMsg = error.message;
        }

        // Bắn Toast thông báo
        messageService.add({
          severity: error.status >= 500 ? 'error' : 'warn',
          summary: `Lỗi ${error.status ? error.status : 'Hệ Thống'}`,
          detail: errorMsg,
          life: 5000,
        });
      }

      return throwError(() => error);
    }),
  );
};
