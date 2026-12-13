import { Directive, TemplateRef, ViewContainerRef, effect, inject, input } from '@angular/core';
import { AuthorizationFacade } from './authorization.facade';
import { AuthorizationPolicy } from './authorization.model';
/** One source for action visibility; route/server authorization remains independent. */
@Directive({ selector: '[hasPermission]', standalone: true })
export class HasPermissionDirective {

  readonly hasPermission = input.required<string | AuthorizationPolicy>();

  private readonly authz = inject(AuthorizationFacade);
  private readonly template = inject(TemplateRef);
  private readonly container = inject(ViewContainerRef);
  private visible = false;

  constructor() {
    effect(() => {
      const value = this.hasPermission();
      const allowed =
        typeof value === 'string' ? this.authz.can(value) : this.authz.canAccess(value);
      if (allowed === this.visible) return;
      this.visible = allowed;

      if (allowed) this.container.createEmbeddedView(this.template);
      
      else this.container.clear();
    });
  }
}
