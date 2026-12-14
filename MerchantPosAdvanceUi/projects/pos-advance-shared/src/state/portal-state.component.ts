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
    <section
      class="portal-state"
      [class]="'portal-state portal-state--' + kind()"
      [attr.role]="kind() === 'error' ? 'alert' : 'status'"
      aria-live="polite"
      [attr.aria-busy]="kind() === 'loading' ? 'true' : null"
    >
      <div class="portal-state__header">
        <span class="portal-state__label">{{ stateLabel() }}</span>
        @if (displayCode()) {
          <code class="portal-state__code">{{ displayCode() }}</code>
        }
      </div>
      <h2 class="portal-state__title">{{ title() }}</h2>
      @if (description()) {
        <p class="portal-state__description">{{ description() }}</p>
      }
      @if (kind() === 'loading') {
        <div class="portal-state__skeleton" aria-hidden="true">
          <div class="portal-state__skeleton-line portal-state__skeleton-line--wide"></div>
          <div class="portal-state__skeleton-line portal-state__skeleton-line--medium"></div>
        </div>
      }
    </section>
  `,
  styles: [`
    .portal-state {
      border: 1px solid var(--border-subtle, var(--color-border-subtle));
      border-left: 3px solid var(--border-strong, var(--color-border-subtle));
      background: var(--surface-card, var(--color-surface));
      color: var(--text-primary, var(--color-text-primary));
      border-radius: var(--radius-card, 0.625rem);
      padding: 1.25rem 1.5rem;
      display: flex;
      flex-direction: column;
      gap: 0.5rem;
    }
    .portal-state--error {
      border-left-color: var(--color-alertError-200);
      background: var(--status-error-bg, var(--color-surface));
    }
    .portal-state--blocked {
      border-left-color: var(--color-alertWarning-200);
      background: var(--surface-card, var(--color-surface));
    }
    .portal-state--loading {
      border-left-color: var(--color-brand-primary);
    }
    .portal-state--empty {
      border-left-color: var(--border-default, var(--color-border-subtle));
    }
    .portal-state__header {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 0.5rem;
    }
    .portal-state__label {
      font-size: var(--text-xs, 0.75rem);
      font-weight: 600;
      color: var(--text-muted, var(--color-text-secondary));
    }
    .portal-state--error .portal-state__label {
      color: var(--status-error-text, var(--color-alertError-200));
    }
    .portal-state--blocked .portal-state__label {
      color: var(--status-warning-text, var(--color-alertWarning-200));
    }
    .portal-state__title {
      margin: 0;
      font-size: var(--text-h3, 1.125rem);
      font-weight: 600;
      line-height: 1.35;
      color: var(--text-primary, var(--color-text-primary));
    }
    .portal-state__description {
      margin: 0;
      font-size: var(--text-small, 0.875rem);
      line-height: 1.5;
      color: var(--text-secondary, var(--color-text-secondary));
      max-width: 68ch;
    }
    .portal-state__code {
      font-family: var(--font-mono, monospace);
      font-size: var(--text-xs, 0.75rem);
      padding: 0.125rem 0.5rem;
      border-radius: var(--radius-btn-sm, 0.375rem);
      border: 1px solid var(--border-subtle, var(--color-border-subtle));
      background: var(--surface-subtle, var(--color-surface-subtle));
      color: var(--text-secondary, var(--color-text-secondary));
    }
    .portal-state__skeleton {
      display: flex;
      flex-direction: column;
      gap: 0.5rem;
      margin-top: 0.5rem;
    }
    .portal-state__skeleton-line {
      height: 0.75rem;
      border-radius: var(--radius-btn-sm, 0.375rem);
      background: var(--surface-subtle, var(--color-surface-subtle));
    }
    .portal-state__skeleton-line--wide { width: 70%; }
    .portal-state__skeleton-line--medium { width: 45%; }
  `],
})
export class PortalStateComponent {
  readonly kind = input.required<PortalStateKind>();
  readonly title = input.required<string>();
  readonly description = input<string>('');
  /** Mã trạng thái hiển thị (ACCESS_DENIED, BLOCKED_AUTHORIZATION_CATALOGUE...). */
  readonly code = input<string>('');

  /** Nhãn tiếng Việt tường minh theo trạng thái, không chỉ dựa vào màu sắc. */
  readonly stateLabel = computed(() => {
    switch (this.kind()) {
      case 'loading':
        return 'Đang xử lý';
      case 'empty':
        return 'Không có dữ liệu';
      case 'error':
        return 'Lỗi truy cập hoặc hệ thống';
      case 'blocked':
        return 'Chờ tích hợp hợp đồng Backend';
    }
  });

  /** Mã hiển thị: ưu tiên mã caller truyền, blocked mặc định BLOCKED_BACKEND_ENDPOINT. */
  readonly displayCode = computed(() =>
    this.code() || (this.kind() === 'blocked' ? 'BLOCKED_BACKEND_ENDPOINT' : ''),
  );
}
