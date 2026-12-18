import { Directive, TemplateRef, ViewContainerRef, effect, inject, input } from '@angular/core';
import { AuthorizationFacade } from './authorization.facade';
import { AuthzContextService } from './authz-context.service';
import { AuthorizationPolicy } from './authorization.model';

/**
 * Ẩn hẳn thành phần thiếu quyền (WC-04). Input cũ string hoặc
 * AuthorizationPolicy giữ nguyên ngữ nghĩa; mảng là khả năng mới,
 * mặc định 'all' (fail-closed), đổi bằng hasPermissionMode='any'.
 */
@Directive({ selector: '[hasPermission]', standalone: true })
export class HasPermissionDirective {
  readonly hasPermission = input.required<string | readonly string[] | AuthorizationPolicy>();
  readonly hasPermissionMode = input<'all' | 'any'>('all');

  // Inject facade để chắc chắn nguồn quyền đã đăng ký vào helper.
  private readonly facade = inject(AuthorizationFacade);
  private readonly authz = inject(AuthzContextService);
  private readonly template = inject(TemplateRef);
  private readonly container = inject(ViewContainerRef);
  private isPermissionList(
    value: string | readonly string[] | AuthorizationPolicy,
  ): value is readonly string[] {
    return Array.isArray(value);
  }
  private hasView = false;

  constructor() {
    void this.facade;
    effect(() => {
      const value = this.hasPermission();
      const codes = Array.isArray(value) ? (value as readonly string[]) : null;
      const allowed = typeof value === 'string'
        ? this.authz.can(value)
        : this.isPermissionList(value)
          ? (this.hasPermissionMode() === 'any' ? this.authz.canAny(value) : this.authz.canAll(value))
          : this.authz.canAccess(value);
      if (allowed === this.hasView) return;
      this.hasView = allowed;
      if (allowed) this.container.createEmbeddedView(this.template);
      else this.container.clear();
    });
  }
}
