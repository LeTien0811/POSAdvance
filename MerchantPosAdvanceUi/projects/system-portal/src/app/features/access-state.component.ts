import { Component, inject } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { PortalStateComponent, PortalStateKind } from '@pos-advance/shared';

/** Mô tả trang trạng thái truy cập khai báo trong route data. */
export interface AccessStateData {
  readonly kind: PortalStateKind;
  readonly title: string;
  readonly description: string;
  /** Mã trạng thái rõ ràng: ACCESS_DENIED hoặc BLOCKED_AUTHORIZATION_CATALOGUE. */
  readonly code: string;
}

/**
 * Trang trạng thái truy cập của System Portal, nằm ngoài layout quản trị.
 * Dùng cho ACCESS_DENIED (actor nghiệp vụ), BLOCKED_AUTHORIZATION_CATALOGUE
 * (Backend chưa công bố bằng chứng/catalogue hệ thống) và lỗi hệ thống;
 * không hiển thị navigation quản trị cho actor chưa được xác minh.
 */
@Component({
  selector: 'app-system-access-state',
  standalone: true,
  imports: [PortalStateComponent],
  template: `
    <main class="access-state">
      <div class="access-state__card">
        <p class="access-state__brand">POS Advance - System Portal</p>
        <pos-portal-state
          [kind]="state.kind"
          [title]="state.title"
          [description]="state.description"
          [code]="state.code"
        />
        <div class="access-state__actions">
          @if (state.code === 'UNAUTHENTICATED') {
            <button type="button" class="btn-md btn-primary" (click)="login()">Đăng nhập System Portal</button>
            <button type="button" class="btn-md btn-secondary" (click)="reload()">Kiểm tra lại</button>
          } @else {
            <button type="button" class="btn-md btn-primary" (click)="reload()">Kiểm tra lại</button>
          }
        </div>
      </div>
    </main>
  `,
  styles: [`
    .access-state {
      min-height: 100vh;
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 1.5rem;
      background: var(--surface-ground, var(--color-canvas));
      color: var(--text-primary, var(--color-text-primary));
    }
    .access-state__card {
      width: 100%;
      max-width: 36rem;
      display: flex;
      flex-direction: column;
      gap: 1rem;
    }
    .access-state__brand {
      margin: 0;
      font-size: var(--text-small, 0.875rem);
      font-weight: 600;
      color: var(--text-muted, var(--color-text-secondary));
    }
    .access-state__actions {
      display: flex;
      flex-wrap: wrap;
      gap: 0.75rem;
    }
  `],
})
export class SystemAccessStateComponent {
  private readonly route = inject(ActivatedRoute);

  readonly state = this.route.snapshot.data as AccessStateData;

  login(): void {
    if (typeof window !== 'undefined') {
      window.location.assign('/oauth2/authorization/keycloak');
    }
  }

  reload(): void {
    if (typeof window !== 'undefined') {
      window.location.assign('/dashboard');
    }
  }
}
