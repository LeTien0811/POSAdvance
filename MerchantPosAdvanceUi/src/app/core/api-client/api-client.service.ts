import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpErrorResponse, HttpHeaders, HttpParams } from '@angular/common/http';
import { Observable, firstValueFrom } from 'rxjs';
import { NotificationService } from '../notifications/notification.service';
import { NGXLogger } from '../services/systems/logger.service';

export interface ApiRequestOptions {
  headers?: HttpHeaders | { [header: string]: string | string[] };
  params?: HttpParams | { [param: string]: string | number | boolean | Date | null | undefined };
  showToastOnError?: boolean;
  customErrorMessage?: string;
}

@Injectable({
  providedIn: 'root',
})
export class ApiClientService {
  private readonly http = inject(HttpClient);
  private readonly notificationService = inject(NotificationService);
  private readonly logger = inject(NGXLogger);

  private readonly baseUrl: string = import.meta.env?.['NG_APP_BACKEND_URL'] || '';

  /**
   * Phương thức wrapper chung với cơ chế try-catch tập trung.
   * Chuyển đổi Observable sang Promise. Không tự động bắn Toast nếu không được yêu cầu rõ ràng,
   * tránh gây trùng lặp với Error State nội dòng của Component.
   */
  async request<T>(
    method: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE',
    path: string,
    body?: unknown,
    options?: ApiRequestOptions,
  ): Promise<T> {
    const url = this.buildUrl(path);
    const httpParams = this.formatParams(options?.params);
    const headers = options?.headers instanceof HttpHeaders
      ? options.headers
      : new HttpHeaders(options?.headers || {});

    this.logger.debug(`[ApiClientService] ${method} -> ${url}`, { body, params: options?.params });

    try {
      let request$: Observable<T>;
      switch (method) {
        case 'GET':
          request$ = this.http.get<T>(url, { params: httpParams, headers });
          break;
        case 'POST':
          request$ = this.http.post<T>(url, body, { params: httpParams, headers });
          break;
        case 'PUT':
          request$ = this.http.put<T>(url, body, { params: httpParams, headers });
          break;
        case 'PATCH':
          request$ = this.http.patch<T>(url, body, { params: httpParams, headers });
          break;
        case 'DELETE':
          request$ = this.http.delete<T>(url, { params: httpParams, headers });
          break;
        default:
          throw new Error(`Unsupported HTTP method: ${method}`);
      }

      const response = await firstValueFrom(request$, { defaultValue: undefined as T });
      this.logger.debug(`[ApiClientService] ${method} SUCCESS <- ${url}`, response);
      return response;
    } catch (error) {
      const formattedMessage = this.extractErrorMessage(error, options?.customErrorMessage);
      this.logger.error(`[ApiClientService] ${method} FAILED <- ${url}: ${formattedMessage}`, error);

      // Chỉ hiển thị Toast khi Component yêu cầu rõ ràng qua showToastOnError: true
      if (options?.showToastOnError) {
        this.notificationService.error(formattedMessage, 'Yêu cầu API thất bại');
      }

      // Re-throw để caller xử lý trạng thái hiển thị (Error State)
      throw error;
    }
  }

  /**
   * Shorthand GET request
   */
  async get<T>(
    path: string,
    params?: HttpParams | { [param: string]: string | number | boolean | Date | null | undefined },
    options?: Omit<ApiRequestOptions, 'params'>,
  ): Promise<T> {
    return this.request<T>('GET', path, undefined, { ...options, params });
  }

  /**
   * Shorthand POST request
   */
  async post<T>(path: string, body?: unknown, options?: ApiRequestOptions): Promise<T> {
    return this.request<T>('POST', path, body, options);
  }

  /**
   * Shorthand PUT request
   */
  async put<T>(path: string, body?: unknown, options?: ApiRequestOptions): Promise<T> {
    return this.request<T>('PUT', path, body, options);
  }

  /**
   * Shorthand PATCH request
   */
  async patch<T>(path: string, body?: unknown, options?: ApiRequestOptions): Promise<T> {
    return this.request<T>('PATCH', path, body, options);
  }

  /**
   * Shorthand DELETE request
   */
  async delete<T>(path: string, options?: ApiRequestOptions): Promise<T> {
    return this.request<T>('DELETE', path, undefined, options);
  }

  /**
   * Xây dựng URL hoàn chỉnh kết hợp baseUrl
   */
  private buildUrl(path: string): string {
    if (path.startsWith('http://') || path.startsWith('https://')) {
      return path;
    }
    const cleanBase = this.baseUrl.replace(/\/+$/, '');
    const cleanPath = path.startsWith('/') ? path : `/${path}`;
    return `${cleanBase}${cleanPath}`;
  }

  /**
   * Định dạng Query Parameters
   */
  private formatParams(
    params?: HttpParams | { [param: string]: string | number | boolean | Date | null | undefined },
  ): HttpParams {
    if (!params) return new HttpParams();
    if (params instanceof HttpParams) return params;

    let httpParams = new HttpParams();
    Object.keys(params).forEach((key) => {
      const val = params[key];
      if (val !== null && val !== undefined) {
        httpParams = httpParams.append(
          key,
          val instanceof Date ? val.toISOString() : val.toString(),
        );
      }
    });
    return httpParams;
  }

  /**
   * Trích xuất thông báo lỗi người dùng dễ hiểu
   */
  private extractErrorMessage(error: unknown, fallbackMessage?: string): string {
    if (fallbackMessage) return fallbackMessage;

    if (error instanceof HttpErrorResponse) {
      if (error.status === 0) {
        return 'Không thể kết nối tới máy chủ. Vui lòng kiểm tra kết nối mạng.';
      }
      if (error.status === 401) {
        return 'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.';
      }
      if (error.status === 403) {
        return 'Bạn không có quyền thực hiện thao tác này.';
      }
      if (error.status === 404) {
        return 'Tài nguyên yêu cầu không tồn tại.';
      }
      if (error.error?.message) {
        return error.error.message;
      }
      if (typeof error.error === 'string') {
        return error.error;
      }
      return `Lỗi máy chủ (${error.status}): ${error.statusText || 'Vui lòng thử lại sau.'}`;
    }

    if (error instanceof Error) {
      return error.message;
    }

    return 'Đã xảy ra lỗi không xác định trong quá trình gửi yêu cầu.';
  }
}
