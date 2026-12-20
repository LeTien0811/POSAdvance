import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { MessageService } from 'primeng/api';
import { catchError, throwError } from 'rxjs';
import { SILENT_AUTH_CHECK } from './auth-http-context';
import { userErrorMessage } from './error-message-mapper';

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
        // Chuẩn hóa chữ hiển thị: không hiện mã lỗi thô hay "Lỗi 404"
        // cho người dùng. Mọi lỗi (kể cả lỗi lạ/500/mất mạng) vẫn có
        // toast để nhận biết, chỉ khác là câu chữ đã rõ ràng.
        const message = userErrorMessage(error);
        messageService.add({
          severity: error.status >= 500 ? 'error' : 'warn',
          summary: message.summary,
          detail: message.detail,
          life: message.life,
        });
      }

      return throwError(() => error);
    }),
  );
};
