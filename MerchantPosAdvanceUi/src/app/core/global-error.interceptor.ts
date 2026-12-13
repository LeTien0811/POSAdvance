import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { MessageService } from 'primeng/api';
import { catchError, throwError } from 'rxjs';

export const globalErrorInterceptor: HttpInterceptorFn = (req, next) => {
  const messageService = inject(MessageService);

  return next(req).pipe(
    catchError((error: HttpErrorResponse) => {
      // Bỏ qua lỗi 401 vì auth.interceptor.ts đã xử lý logic Refresh Token/Logout
      if (error.status !== 401) {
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
