import { AuthorizationInvalidationService } from '../../authorization/authorization-invalidation.service';
import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpErrorResponse, HttpHeaders, HttpParams } from '@angular/common/http';
import { Router } from '@angular/router';
import { Observable, throwError } from 'rxjs';
import { catchError, tap } from 'rxjs/operators';
import { NGXLogger } from './logger.service';
@Injectable({
  providedIn: 'root',
})
export class ApiService {
  private readonly http = inject(HttpClient);
  private readonly invalidation = inject(AuthorizationInvalidationService);
  private readonly logger = inject(NGXLogger);
  private readonly router = inject(Router);

  private readonly baseUrl = import.meta.env['NG_APP_BACKEND_URL'];

  /**
   * Phương thức GET để lấy dữ liệu từ server.
   * @param path Đường dẫn endpoint (ví dụ: '/api/v1/dashboard-overview').
   * @param params Các tham số truy vấn (Query Parameters).
   * @param headers Các tiêu đề bổ sung (HTTP Headers).
   * @returns Luồng Observable chứa kết quả của yêu cầu.
   */

  get<T>(
    path: string,
    params?:
      | HttpParams
      | {
          [param: string]: any;
        },
    headers?: HttpHeaders,
  ): Observable<T> {
    const url = this.buildUrl(path);

    let httpParams = params instanceof HttpParams ? params : new HttpParams();
    if (params && !(params instanceof HttpParams)) {
      Object.keys(params).forEach((key) => {
        const value = params[key];
        if (value !== null && value !== undefined) {
          httpParams = httpParams.append(
            key,
            value instanceof Date ? value.toISOString() : value.toString(),
          );
        }
      });
    }

    this.logger.debug(`ApiService.get: Bắt đầu gọi API tới ${url}`, params);

    return this.http.get<T>(url, { params: httpParams, headers }).pipe(
      tap((response) => this.logger.debug(`ApiService.get: Thành công từ ${url}`, /\/(staff|store)-invitations(?:[/?]|$)/.test(path) ? "[redacted]" : response)),
      catchError((error) => this.handleError(error, `GET ${url}`)),
    );
  }

  /** Private evidence bytes use the same interceptor/session/error handling as JSON. */
  getBlob(path: string): Observable<Blob> {
    return this.http.get(this.buildUrl(path), { responseType: 'blob' }).pipe(
      catchError(error => this.handleError(error, `GET ${path}`)),
    );
  }

  /**
   * Phương thức POST để tạo mới dữ liệu.
   * @param path Đường dẫn endpoint.
   * @param body Nội dung request body.
   * @param headers Các tiêu đề bổ sung.
   * @returns Luồng Observable chứa kết quả trả về.
   */
  post<T>(path: string, body: unknown, headers?: HttpHeaders): Observable<T> {
    const url = this.buildUrl(path);
    this.logger.debug(`ApiService.post: Bắt đầu gọi API tới ${url}`, /\/(staff|store)-invitations(?:[/?]|$)/.test(path) ? "[redacted]" : body);

    return this.http.post<T>(url, body, { headers }).pipe(
      tap((response) => this.logger.debug(`ApiService.post: Thành công từ ${url}`, /\/(staff|store)-invitations(?:[/?]|$)/.test(path) ? "[redacted]" : response)),
      catchError((error) => this.handleError(error, `POST ${url}`)),
    );
  }

  /**
   * Phương thức PUT để cập nhật toàn bộ dữ liệu.
   * @param path Đường dẫn endpoint.
   * @param body Nội dung request body.
   * @param headers Các tiêu đề bổ sung.
   * @returns Luồng Observable chứa kết quả trả về.
   */
  put<T>(path: string, body: unknown, headers?: HttpHeaders): Observable<T> {
    const url = this.buildUrl(path);
    this.logger.debug(`ApiService.put: Bắt đầu gọi API tới ${url}`, body);

    return this.http.put<T>(url, body, { headers }).pipe(
      tap((response) => this.logger.debug(`ApiService.put: Thành công từ ${url}`, response)),
      catchError((error) => this.handleError(error, `PUT ${url}`)),
    );
  }

  /**
   * Phương thức PATCH để cập nhật một phần dữ liệu.
   * @param path Đường dẫn endpoint.
   * @param body Nội dung request body.
   * @param headers Các tiêu đề bổ sung.
   * @returns Luồng Observable chứa kết quả trả về.
   */
  patch<T>(path: string, body: unknown, headers?: HttpHeaders): Observable<T> {
    const url = this.buildUrl(path);
    this.logger.debug(`ApiService.patch: Bắt đầu gọi API tới ${url}`, body);

    return this.http.patch<T>(url, body, { headers }).pipe(
      tap((response) => this.logger.debug(`ApiService.patch: Thành công từ ${url}`, response)),
      catchError((error) => this.handleError(error, `PATCH ${url}`)),
    );
  }

  /**
   * Phương thức DELETE để xóa dữ liệu.
   * @param path Đường dẫn endpoint.
   * @param headers Các tiêu đề bổ sung.
   * @returns Luồng Observable chứa kết quả trả về.
   */
  delete<T>(path: string, headers?: HttpHeaders): Observable<T> {
    const url = this.buildUrl(path);
    this.logger.debug(`ApiService.delete: Bắt đầu gọi API tới ${url}`);

    return this.http.delete<T>(url, { headers }).pipe(
      tap((response) => this.logger.debug(`ApiService.delete: Thành công từ ${url}`, response)),
      catchError((error) => this.handleError(error, `DELETE ${url}`)),
    );
  }

  /**
   * Ghép đường dẫn path với baseUrl.
   * @param path Đường dẫn tương đối hoặc tuyệt đối.
   */
  private buildUrl(path: string): string {
    if (
      path.startsWith('http://') ||
      path.startsWith('https://') ||
      path.startsWith('http://localhost:8083')
    ) {
      const clean = path.trim().replace('http://localhost:8083', '');
      const cleanPath = clean.startsWith('/') ? clean : `/${clean}`;
      return `${cleanPath.trim()}`;
    }
    const cleanPath = path.startsWith('/') ? path : `/${path}`;
    return `${cleanPath.trim()}`;
  }

  /**
   * Bộ xử lý lỗi tập trung cho các yêu cầu HTTP.
   * @param error Lỗi phát sinh từ HttpClient.
   * @param action Tên hành động hoặc URL phát sinh lỗi.
   */
  private handleError(error: HttpErrorResponse, action: string): Observable<never> {
    this.logger.error(`ApiService: Gặp lỗi khi thực hiện ${action}`, error);
    if (error.status === 403 && (error.error?.message === 'EMAIL_VERIFICATION_REQUIRED' || error.error?.message === 'EMAIL_NOT_VERIFIED')) {
      if (!this.router.url.startsWith('/verify-email')) {
        this.router.navigate(['/verify-email']);
      }
      return throwError(() => error);
    }
    if ((error.status === 401 || error.status === 403) && !action.includes("/authorization/context")) this.invalidation.denied.next(error.status);

    const isPublicPage =
      this.router.url === '/' ||
      this.router.url === '' ||
      this.router.url.includes('/setup-wizard');

    if (error.status === 0 && !isPublicPage) {
      this.logger.error(
        'ApiService: Không thể kết nối tới Backend (status 0). Đang chuyển hướng tới trang /server-error...',
      );
      this.router.navigate(['/server-error']);
    }

    let errorMessage = 'Đã có lỗi xảy ra kết nối hệ thống.';
    if (error.error instanceof ErrorEvent) {
      // Lỗi phía client/mạng
      errorMessage = `Lỗi kết nối: ${error.error.message}`;
    } else if (error.error && typeof error.error === 'object' && error.error.message) {
      // Lỗi trả về từ API của Spring Boot backend
      errorMessage = error.error.message;
    } else if (error.status === 401) {
      errorMessage = 'Phiên đăng nhập đã hết hạn hoặc không hợp lệ (401 Unauthorized).';
    } else if (error.message) {
      errorMessage = error.message;
    }

    const customError = new Error(errorMessage);
    Object.assign(customError, {
      status: error.status,
      originalError: error,
      error: error.error,
    });
    return throwError(() => customError);
  }
}
