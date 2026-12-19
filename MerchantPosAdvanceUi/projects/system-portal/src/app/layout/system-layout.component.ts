import { Component, computed, inject, signal } from '@angular/core';
import { SystemSessionService } from '../core/system-session.service';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

/** Mục điều hướng của System Portal, tách biệt với Merchant Portal. */
interface SystemNavItem {
  readonly path: string;
  readonly label: string;
  readonly group: 'SYSTEM' | 'AI';
  /** View catalogue AUTH-11; vắng mặt = luôn hiện cho System member. */
  readonly viewId?: string;
}

const SYSTEM_NAVIGATION: readonly SystemNavItem[] = [
  { path: '/dashboard', group: 'SYSTEM', label: 'Tổng quan hệ thống' },
  { path: '/system-members', group: 'SYSTEM', viewId: 'SYSTEM_MEMBERS', label: 'System Members' },
  { path: '/member-directory', group: 'SYSTEM', viewId: 'SYSTEM_MEMBERS', label: 'Member Directory' },
  { path: '/system-roles', group: 'SYSTEM', viewId: 'SYSTEM_ROLES', label: 'System Roles & Permissions' },
  { path: '/system-categories', group: 'SYSTEM', viewId: 'SYSTEM_CATALOG', label: 'System Category' },
  { path: '/system-products', group: 'SYSTEM', viewId: 'SYSTEM_PRODUCTS', label: 'Sản phẩm mẫu hệ thống' },
  { path: '/system-units', group: 'SYSTEM', viewId: 'SYSTEM_UOM', label: 'Đơn vị tính hệ thống' },
  { path: '/system-vat-classifications', group: 'SYSTEM', viewId: 'SYSTEM_VAT', label: 'Phân loại thuế GTGT' },
  { path: '/system-audit', group: 'SYSTEM', viewId: 'SYSTEM_AUDIT', label: 'System Audit' },
  { path: '/machine/rules', group: 'AI', viewId: 'AI_RULE_GOVERNANCE', label: 'AI Rule Governance' },
  { path: '/machine/legal-knowledge', group: 'AI', viewId: 'AI_KNOWLEDGE_REVIEW', label: 'Legal Knowledge & Review' },
  { path: '/machine/models', group: 'AI', viewId: 'AI_MODELS', label: 'Model Lifecycle' },
  { path: '/machine/model-evaluation', group: 'AI', viewId: 'AI_MODELS', label: 'Model Evaluation' },
  { path: '/machine/fine-tuning', group: 'AI', viewId: 'AI_MODELS', label: 'Fine-tuning & Quantization' },
  { path: '/machine/runtime', group: 'AI', viewId: 'AI_RUNTIME', label: 'Inference Runtime CPU/GPU' },
  { path: '/machine/jobs', group: 'AI', viewId: 'AI_JOBS', label: 'Job Management & DLQ' },
  { path: '/machine/data-governance', group: 'AI', viewId: 'AI_DATA_GOVERNANCE', label: 'Data Governance & Retention' },
  { path: '/machine/membership-projection', group: 'AI', viewId: 'AI_MEMBERSHIP_RECONCILIATION', label: 'Membership Projection' },
];

/**
 * Layout riêng cho System Administrator/System Member.
 * Dùng chung Design System (global stylesheet, CSS variable, PrimeNG Aura)
 * với Merchant Portal; hỗ trợ responsive drawer trên tablet/mobile.
 * Menu chỉ là lớp giao diện, Backend quyết định quyền từng API.
 */
@Component({
  selector: 'app-system-layout',
  standalone: true,
  imports: [RouterLink, RouterLinkActive, RouterOutlet],
  template: `
    <div class="system-shell">
      <a href="#system-main-content" class="system-shell__skip">Chuyển đến nội dung chính</a>

      @if (mobileMenuOpen()) {
        <div
          class="system-shell__backdrop"
          (click)="closeMobileMenu()"
          aria-hidden="true"
        ></div>
      }

      <aside
        class="system-shell__nav"
        [class.is-open]="mobileMenuOpen()"
        aria-label="Điều hướng quản trị hệ thống"
      >
        <div class="system-shell__brand-row">
          <div class="system-shell__brand-wrap">
            <picture class="system-shell__brand-icon">
              <source srcset="assets/brand/brand-mark.webp" type="image/webp" />
              <img src="assets/brand/brand-mark.png" alt="POSAdvance" width="28" height="28" decoding="async" />
            </picture>
            <div class="system-shell__brand-group">
              <span class="system-shell__brand">POSAdvance</span>
              <span class="system-shell__subtitle">System Portal</span>
            </div>
          </div>
          <button
            type="button"
            class="system-shell__close-btn"
            (click)="closeMobileMenu()"
            aria-label="Đóng thanh điều hướng"
          >
            <i class="pi pi-times" aria-hidden="true"></i>
          </button>
        </div>

        <nav class="system-shell__menu" aria-label="Phân hệ quản trị hệ thống">
          @if (systemNav().length) {
            <div class="system-shell__group">
              <p class="system-shell__group-label">Quản trị hệ thống</p>
              @for (item of systemNav(); track item.path) {
                <a
                  [routerLink]="item.path"
                  routerLinkActive="is-active"
                  (click)="closeMobileMenu()"
                >
                  {{ item.label }}
                </a>
              }
            </div>
          }

          @if (aiNav().length) {
            <div class="system-shell__group">
              <p class="system-shell__group-label">AI &amp; Machine Operations</p>
              @for (item of aiNav(); track item.path) {
                <a
                  [routerLink]="item.path"
                  routerLinkActive="is-active"
                  (click)="closeMobileMenu()"
                >
                  {{ item.label }}
                </a>
              }
            </div>
          }
        </nav>
      </aside>

      <div class="system-shell__content">
        <header class="system-shell__topbar" role="banner">
          <div class="system-shell__topbar-left">
            <button
              type="button"
              class="system-shell__menu-btn"
              (click)="toggleMobileMenu()"
              [attr.aria-expanded]="mobileMenuOpen()"
              aria-label="Mở thanh điều hướng hệ thống"
            >
              <i class="pi pi-bars" aria-hidden="true"></i>
            </button>
            <span class="system-shell__portal-context">Quản trị nền tảng POS Advance</span>
          </div>

          <div class="system-shell__topbar-right">
            <button
              type="button"
              class="system-shell__theme-btn"
              (click)="toggleTheme()"
              [attr.aria-label]="isDarkMode() ? 'Chuyển sang giao diện sáng' : 'Chuyển sang giao diện tối'"
              [title]="isDarkMode() ? 'Chuyển sang giao diện sáng' : 'Chuyển sang giao diện tối'"
            >
              <i [class]="isDarkMode() ? 'pi pi-sun' : 'pi pi-moon'" aria-hidden="true"></i>
            </button>
          </div>
        </header>

        <main id="system-main-content" class="system-shell__main">
          <router-outlet></router-outlet>
        </main>
      </div>
    </div>
  `,
  styles: [`
    .system-shell {
      display: flex;
      min-height: 100vh;
      background: var(--surface-ground, var(--color-canvas));
      color: var(--text-primary, var(--color-text-primary));
    }
    .system-shell__skip {
      position: absolute;
      left: -9999px;
      top: 0;
      z-index: 1000;
      padding: 0.5rem 1rem;
      background: var(--color-brand-primary);
      color: var(--text-on-brand);
      border-radius: var(--radius-btn-sm);
    }
    .system-shell__skip:focus {
      left: 1rem;
      top: 1rem;
    }
    .system-shell__backdrop {
      position: fixed;
      inset: 0;
      z-index: 40;
      background: rgba(23, 27, 24, 0.45);
    }
    .system-shell__nav {
      width: 16.5rem;
      flex-shrink: 0;
      display: flex;
      flex-direction: column;
      background: var(--sidebar-bg, var(--color-surface));
      border-right: 1px solid var(--border-subtle, var(--color-border-subtle));
    }
    .system-shell__brand-row {
      display: flex;
      align-items: center;
      justify-content: space-between;
      padding: 1rem 1.25rem;
      border-bottom: 1px solid var(--border-subtle, var(--color-border-subtle));
    }
    .system-shell__brand-wrap {
      display: flex;
      align-items: center;
      gap: 0.625rem;
      min-width: 0;
    }
    .system-shell__brand-icon img {
      width: 1.75rem;
      height: 1.75rem;
      border-radius: 0.375rem;
      object-fit: contain;
      display: block;
    }
    .system-shell__brand-group {
      display: flex;
      flex-direction: column;
      gap: 0.125rem;
    }
    .system-shell__brand {
      color: var(--text-primary, var(--color-text-primary));
      font-size: 1rem;
      font-weight: 600;
      line-height: 1.25;
    }
    .system-shell__subtitle {
      color: var(--text-muted, var(--color-text-secondary));
      font-size: var(--text-xs, 0.75rem);
      line-height: 1.2;
    }
    .system-shell__close-btn {
      display: none;
      width: 2rem;
      height: 2rem;
      align-items: center;
      justify-content: center;
      border-radius: var(--radius-btn-sm, 0.375rem);
      border: 1px solid var(--border-default, var(--color-border-subtle));
      background: var(--surface-card, var(--color-surface));
      color: var(--text-secondary, var(--color-text-secondary));
      cursor: pointer;
    }
    .system-shell__menu {
      flex: 1;
      overflow-y: auto;
      padding: 1rem 0.75rem;
      display: flex;
      flex-direction: column;
      gap: 1.25rem;
    }
    .system-shell__group {
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
    }
    .system-shell__group-label {
      margin: 0 0 0.375rem 0;
      padding: 0 0.625rem;
      font-size: var(--text-xs, 0.75rem);
      font-weight: 600;
      color: var(--text-muted, var(--color-text-secondary));
    }
    .system-shell__nav a {
      display: block;
      color: var(--text-secondary, var(--color-text-secondary));
      text-decoration: none;
      font-size: var(--text-small, 0.875rem);
      font-weight: 500;
      padding: 0.55rem 0.75rem;
      border-radius: var(--radius-btn-sm, 0.375rem);
      border-left: 3px solid transparent;
      transition: background-color 0.15s ease, color 0.15s ease;
    }
    .system-shell__nav a:hover {
      background: var(--surface-subtle, var(--color-surface-subtle));
      color: var(--text-primary, var(--color-text-primary));
    }
    .system-shell__nav a:focus-visible {
      outline: 2px solid var(--focus-ring-color, var(--color-brand-primary));
      outline-offset: 2px;
    }
    .system-shell__nav a.is-active {
      color: var(--color-brand-primary);
      background: var(--color-brand-primary-subtle);
      border-left-color: var(--color-brand-primary);
      font-weight: 600;
    }
    .system-shell__content {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
    }
    .system-shell__topbar {
      height: 3.5rem;
      padding: 0 1.25rem;
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 1rem;
      background: var(--header-bg, var(--color-surface));
      border-bottom: 1px solid var(--border-subtle, var(--color-border-subtle));
      position: sticky;
      top: 0;
      z-index: 20;
    }
    .system-shell__topbar-left,
    .system-shell__topbar-right {
      display: flex;
      align-items: center;
      gap: 0.75rem;
      min-width: 0;
    }
    .system-shell__portal-context {
      font-size: var(--text-small, 0.875rem);
      font-weight: 500;
      color: var(--text-secondary, var(--color-text-secondary));
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }
    .system-shell__menu-btn,
    .system-shell__theme-btn {
      width: 2.25rem;
      height: 2.25rem;
      display: inline-flex;
      align-items: center;
      justify-content: center;
      border-radius: var(--radius-btn-sm, 0.375rem);
      border: 1px solid var(--border-subtle, var(--color-border-subtle));
      background: var(--surface-card, var(--color-surface));
      color: var(--text-secondary, var(--color-text-secondary));
      cursor: pointer;
    }
    .system-shell__menu-btn {
      display: none;
    }
    .system-shell__menu-btn:hover,
    .system-shell__theme-btn:hover {
      background: var(--surface-subtle, var(--color-surface-subtle));
      color: var(--text-primary, var(--color-text-primary));
    }
    .system-shell__menu-btn:focus-visible,
    .system-shell__theme-btn:focus-visible,
    .system-shell__close-btn:focus-visible {
      outline: 2px solid var(--focus-ring-color, var(--color-brand-primary));
      outline-offset: 2px;
    }
    .system-shell__main {
      flex: 1;
      min-width: 0;
      padding: 1.5rem;
      max-width: 90rem;
      width: 100%;
    }
    @media (max-width: 1023px) {
      .system-shell__nav {
        position: fixed;
        top: 0;
        bottom: 0;
        left: 0;
        z-index: 50;
        transform: translateX(-100%);
        transition: transform 0.18s ease;
        max-width: 85vw;
      }
      .system-shell__nav.is-open {
        transform: translateX(0);
      }
      .system-shell__menu-btn,
      .system-shell__close-btn {
        display: inline-flex;
      }
      .system-shell__main {
        padding: 1rem;
      }
    }
  `],
})
export class SystemLayoutComponent {
  private readonly session = inject(SystemSessionService);
  readonly mobileMenuOpen = signal(false);
  readonly isDarkMode = signal(
    typeof document !== 'undefined' && document.documentElement.classList.contains('dark'),
  );

  /** Navigation theo View/Action Backend công bố; Backend vẫn kiểm quyền từng API. */
  readonly navigation = computed(() =>
    SYSTEM_NAVIGATION.filter((item) => !item.viewId || this.session.hasView(item.viewId)),
  );
  readonly systemNav = computed(() => this.navigation().filter((item) => item.group === 'SYSTEM'));
  readonly aiNav = computed(() => this.navigation().filter((item) => item.group === 'AI'));

  toggleMobileMenu(): void {
    this.mobileMenuOpen.update((open) => !open);
  }

  closeMobileMenu(): void {
    this.mobileMenuOpen.set(false);
  }

  toggleTheme(): void {
    if (typeof document === 'undefined') return;
    const next = !this.isDarkMode();
    document.documentElement.classList.toggle('dark', next);
    this.isDarkMode.set(next);
  }
}
