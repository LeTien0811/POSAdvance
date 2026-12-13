import { Component, computed, inject } from '@angular/core';
import { SystemSessionService } from '../core/system-session.service';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

/** Mục điều hướng của System Portal, tách biệt với Merchant Portal. */
interface SystemNavItem {
  readonly path: string;
  readonly label: string;
  /** View catalogue AUTH-11; vắng mặt = luôn hiện cho System member. */
  readonly viewId?: string;
}

const SYSTEM_NAVIGATION: readonly SystemNavItem[] = [
  { path: '/dashboard', label: 'Tổng quan hệ thống' },
  { path: '/system-members', viewId: 'SYSTEM_MEMBERS', label: 'System Members' },
  { path: '/system-roles', viewId: 'SYSTEM_ROLES', label: 'System Roles & Permissions' },
  { path: '/system-categories', viewId: 'SYSTEM_CATALOG', label: 'System Category' },
  { path: '/system-audit', viewId: 'SYSTEM_AUDIT', label: 'System Audit' },
  { path: '/machine/rules', viewId: 'AI_RULE_GOVERNANCE', label: 'AI Rule Governance' },
  { path: '/machine/legal-knowledge', viewId: 'AI_KNOWLEDGE_REVIEW', label: 'Legal Knowledge & Review' },
  { path: '/machine/models', viewId: 'AI_MODELS', label: 'Model Lifecycle' },
  { path: '/machine/model-evaluation', viewId: 'AI_MODELS', label: 'Model Evaluation' },
  { path: '/machine/fine-tuning', viewId: 'AI_MODELS', label: 'Fine-tuning & Quantization' },
  { path: '/machine/runtime', viewId: 'AI_RUNTIME', label: 'Inference Runtime CPU/GPU' },
  { path: '/machine/jobs', viewId: 'AI_JOBS', label: 'Job Management & DLQ' },
  { path: '/machine/data-governance', viewId: 'AI_DATA_GOVERNANCE', label: 'Data Governance & Retention' },
  { path: '/machine/membership-projection', viewId: 'AI_MEMBERSHIP_RECONCILIATION', label: 'Membership Projection' },
];

/**
 * Layout riêng cho System Administrator/System Member.
 * Dùng chung Design System (global stylesheet, CSS variable, PrimeNG Aura)
 * với Merchant Portal; chỉ khác navigation và dashboard theo đối tượng.
 * Menu chỉ là lớp giao diện, Backend quyết định quyền từng API.
 */
@Component({
  selector: 'app-system-layout',
  standalone: true,
  imports: [RouterLink, RouterLinkActive, RouterOutlet],
  template: `
    <div class="system-shell">
      <aside class="system-shell__nav">
        <p class="system-shell__brand">POS Advance — System Portal</p>
        <nav aria-label="Điều hướng quản trị hệ thống">
          @for (item of navigation(); track item.path) {
            <a [routerLink]="item.path" routerLinkActive="is-active">{{ item.label }}</a>
          }
        </nav>
      </aside>
      <main class="system-shell__main">
        <router-outlet></router-outlet>
      </main>
    </div>
  `,
  styles: [`
    .system-shell { display: flex; min-height: 100vh; background: var(--color-canvas); }
    .system-shell__nav {
      width: 17rem; padding: 1.25rem; display: flex; flex-direction: column; gap: 1rem;
      background: var(--color-surface); border-right: 1px solid var(--color-border-subtle);
    }
    .system-shell__brand { color: var(--color-text-primary); font-weight: 600; }
    .system-shell__nav nav { display: flex; flex-direction: column; gap: 0.25rem; }
    .system-shell__nav a {
      color: var(--color-text-secondary); text-decoration: none;
      padding: 0.5rem 0.75rem; border-radius: 0.5rem;
    }
    .system-shell__nav a.is-active {
      color: var(--color-brand-primary); background: var(--color-brand-primary-subtle);
    }
    .system-shell__main { flex: 1; padding: 1.5rem; color: var(--color-text-primary); }
  `],
})
export class SystemLayoutComponent {
  private readonly session = inject(SystemSessionService);
  /** Navigation theo View/Action Backend công bố; Backend vẫn kiểm quyền từng API. */
  readonly navigation = computed(() =>
    SYSTEM_NAVIGATION.filter((item) => !item.viewId || this.session.hasView(item.viewId)));
}
