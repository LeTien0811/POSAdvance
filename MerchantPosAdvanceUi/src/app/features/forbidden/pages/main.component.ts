import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { Router, RouterModule } from '@angular/router';
import { AuthorizationFacade } from '../../../core/authorization/authorization.facade';
import { AuthService } from '../../../core/services/merchants/auth.service';
@Component({ selector: 'app-forbidden', standalone: true, imports: [RouterModule], templateUrl: './main.component.html', changeDetection: ChangeDetectionStrategy.OnPush })
export class Forbidden {
  readonly authorization = inject(AuthorizationFacade);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);
  // WC-02 trạng thái trống hai nhánh: còn workspace hợp lệ thì về trang
  // làm việc/tải lại quyền; không còn cấp nào hợp lệ thì đăng xuất.
  logout() { this.auth.logout(); }
  retry() { this.authorization.refresh().subscribe(() => { const target = this.authorization.landingRoute(); if (target !== '/forbidden') this.router.navigateByUrl(target); }); }
}
