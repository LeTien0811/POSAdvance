import { HttpClient } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { catchError, finalize, map, Observable, of, shareReplay, throwError } from 'rxjs';
import { environment } from './environment';

/** Một View/Action do Backend công bố trong catalogue AUTH-11. */
export interface SystemViewAction {
  readonly id: string;
  readonly actions: readonly string[];
}

/**
 * Phiên System Portal: View/Action lấy từ GET /api/v1/authorization/views
 * do Backend xác minh (SystemMembership + grant thật). Chỉ phục vụ điều
 * hướng giao diện, không phải bằng chứng cấp quyền; không suy từ JWT.
 *
 * Bằng chứng thành công được cache trong bộ nhớ suốt phiên trang và các
 * lần gọi đồng thời dùng chung một request đang bay: guard chạy lại khi
 * điều hướng giữa các trang con không được bắn lại /authorization/views.
 * Lỗi không cache; clear() (đăng xuất/chặn truy cập) xóa cả cache để lần
 * thử sau hỏi lại Backend.
 */
@Injectable({ providedIn: 'root' })
export class SystemSessionService {
  private readonly http = inject(HttpClient);
  private readonly _views = signal<readonly SystemViewAction[]>([]);
  readonly views = this._views.asReadonly();
  private cachedEvidence: unknown = null;
  private inFlight: Observable<unknown> | null = null;

  /** Nạp bằng chứng actor một lần; gọi lặp/đồng thời không tạo request mới. */
  loadViews(): Observable<unknown> {
    if (this.cachedEvidence !== null) return of(this.cachedEvidence);
    if (this.inFlight) return this.inFlight;
    this.inFlight = this.http
      .get<unknown>(`${environment.backendUrl}/api/v1/authorization/views`, {
        withCredentials: true,
      })
      .pipe(
        map((evidence) => {
          this.cachedEvidence = evidence;
          this.setViews(evidence);
          return evidence;
        }),
        catchError((error: unknown) => {
          this.cachedEvidence = null;
          this._views.set([]);
          return throwError(() => error);
        }),
        finalize(() => { this.inFlight = null; }),
        shareReplay(1),
      );
    return this.inFlight;
  }

  /** Lưu catalogue Backend trả; payload lạ bị lọc bỏ, không tự cấp View. */
  setViews(payload: unknown): void {
    const views = (payload as { views?: unknown })?.views;
    this._views.set(Array.isArray(views)
      ? views.filter((view): view is SystemViewAction =>
          typeof view === 'object' && view !== null
          && typeof (view as SystemViewAction).id === 'string'
          && Array.isArray((view as SystemViewAction).actions))
      : []);
  }

  hasView(viewId: string): boolean {
    return this._views().some((view) => view.id === viewId);
  }

  clear(): void {
    this.cachedEvidence = null;
    this.inFlight = null;
    this._views.set([]);
  }
}
