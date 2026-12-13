import { Component, computed, input } from '@angular/core';

/** Các trạng thái hiển thị dùng chung giữa hai Portal. */
export type PortalStateKind = 'loading' | 'empty' | 'error' | 'blocked';

/**
 * Trạng thái loading/empty/error/blocked dùng chung.
 * Chỉ dùng CSS variable của Design System hiện có, không hard-code màu.
 * Trạng thái blocked dùng khi Backend chưa có contract thật
 * (BLOCKED_BACKEND_ENDPOINT) thay vì hiển thị dữ liệu giả.
 */
@Component({
  selector: 'pos-portal-state',
  standalone: true,
  template: `
    <section class="portal-state" role="status" aria-live="polite">
      <h2>{{ title() }}</h2>
      <p>{{ description() }}</p>
      @if (displayCode()) {
        <p class="portal-state__code">{{ displayCode() }}</p>
      }
    </section>
  `,
  styles: [`
    .portal-state {
      border: 1px solid var(--color-border-subtle);
      background: var(--color-surface);
      color: var(--color-text-primary);
      border-radius: 0.75rem;
      padding: 1.5rem;
    }
    .portal-state p { color: var(--color-text-secondary); }
    .portal-state__code { font-family: monospace; font-size: var(--text-small); }
  `],
})
export class PortalStateComponent {
  readonly kind = input.required<PortalStateKind>();
  readonly title = input.required<string>();
  readonly description = input<string>('');
  /** Mã trạng thái hiển thị (ACCESS_DENIED, BLOCKED_AUTHORIZATION_CATALOGUE...). */
  readonly code = input<string>('');

  /** Mã hiển thị: ưu tiên mã caller truyền, blocked mặc định BLOCKED_BACKEND_ENDPOINT. */
  readonly displayCode = computed(() =>
    this.code() || (this.kind() === 'blocked' ? 'BLOCKED_BACKEND_ENDPOINT' : ''),
  );
}
