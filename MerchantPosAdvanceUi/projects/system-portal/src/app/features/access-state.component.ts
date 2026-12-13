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
      <pos-portal-state
        [kind]="state.kind"
        [title]="state.title"
        [description]="state.description"
        [code]="state.code"
      />
    </main>
  `,
  styles: [`
    .access-state {
      min-height: 100vh;
      padding: 2rem;
      background: var(--color-canvas);
      color: var(--color-text-primary);
    }
  `],
})
export class SystemAccessStateComponent {
  private readonly route = inject(ActivatedRoute);

  readonly state = this.route.snapshot.data as AccessStateData;
}
