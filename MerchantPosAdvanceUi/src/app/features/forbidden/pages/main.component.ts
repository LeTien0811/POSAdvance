import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { ActivatedRoute, Router, RouterModule } from '@angular/router';
import { AuthorizationFacade } from '../../../core/authorization/authorization.facade';
import { AuthService } from '../../../core/services/merchants/auth.service';
@Component({ selector: 'app-forbidden', standalone: true, imports: [RouterModule], templateUrl: './main.component.html', changeDetection: ChangeDetectionStrategy.OnPush })
export class Forbidden {
  readonly authorization = inject(AuthorizationFacade);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  /** WC-04: lý do guard chặn, giữ qua F5 bằng queryParams. */
  readonly reason = this.route.snapshot.queryParamMap.get('reason');
  readonly reasonText =
    this.reason === 'WRONG_CONTEXT'
      ? 'Bạn đang ở cấp không gian làm việc khác với chức năng này. Hãy chọn lại không gian làm việc phù hợp.'
      : this.reason === 'UNRESOLVED'
        ? 'Chưa xác định được không gian làm việc hiện tại. Hãy tải lại quyền hoặc chọn lại không gian làm việc.'
        : 'Tài khoản hoặc không gian làm việc hiện tại chưa được cấp quyền cho chức năng này. Hãy kiểm tra phạm vi đang chọn hoặc tải lại quyền truy cập.';
  // WC-02 trạng thái trống hai nhánh: còn workspace hợp lệ thì về trang
  // làm việc/tải lại quyền; không còn cấp nào hợp lệ thì đăng xuất.
  logout() { this.auth.logout(); }
  retry() { this.authorization.refresh().subscribe(() => { const target = this.authorization.landingRoute(); if (target !== '/forbidden') this.router.navigateByUrl(target); }); }
}
