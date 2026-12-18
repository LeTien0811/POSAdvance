import { Injectable, signal } from '@angular/core';

/**
 * WC-03: trạng thái modal xác thực lại ngữ cảnh, single-flight một modal.
 * Service này cố ý không inject AuthorizationFacade/HttpClient để tránh
 * vòng phụ thuộc DI NG0200 qua AuthInterceptor; component modal ở root
 * mới là nơi gọi facade khi người dùng bấm tải lại.
 */
@Injectable({ providedIn: 'root' })
export class WorkspaceContextModalService {
  readonly visible = signal(false);
  readonly error = signal<string | null>(null);
  readonly loading = signal(false);
  private shown = false;

  open(): void {
    if (this.shown) return;
    this.shown = true;
    this.error.set(null);
    this.visible.set(true);
  }

  /** Đóng và reset cờ để lần thu hồi khác trong cùng phiên vẫn bật modal. */
  closeAndReset(): void {
    this.visible.set(false);
    this.loading.set(false);
    this.error.set(null);
    this.shown = false;
  }
}
