import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { Router } from '@angular/router';
import { AuthorizationFacade } from './authorization.facade';
@Component({
  selector: 'app-workspace-landing',
  standalone: true,
  template: '<p class="p-6" role="status">Đang mở không gian làm việc...</p>',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class WorkspaceLandingComponent {
  constructor() {
    const authorization = inject(AuthorizationFacade);
    const router = inject(Router);
    authorization
      .ensureLoaded()
      .subscribe(() => router.navigateByUrl(authorization.landingRoute(), { replaceUrl: true }));
  }
}
