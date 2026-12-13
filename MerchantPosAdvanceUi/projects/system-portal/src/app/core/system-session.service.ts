import { Injectable, signal } from '@angular/core';

/** Một View/Action do Backend công bố trong catalogue AUTH-11. */
export interface SystemViewAction {
  readonly id: string;
  readonly actions: readonly string[];
}

/**
 * Phiên System Portal: View/Action lấy từ GET /api/v1/authorization/views
 * do Backend xác minh (SystemMembership + grant thật). Chỉ phục vụ điều
 * hướng giao diện, không phải bằng chứng cấp quyền; không suy từ JWT.
 */
@Injectable({ providedIn: 'root' })
export class SystemSessionService {
  private readonly _views = signal<readonly SystemViewAction[]>([]);
  readonly views = this._views.asReadonly();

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

  clear(): void { this._views.set([]); }
}
