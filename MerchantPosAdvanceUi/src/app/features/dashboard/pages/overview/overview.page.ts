import { Component, inject } from '@angular/core';
import { AuthorizationFacade } from '../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../core/authorization/permissions';
import { MoneyOverviewPage } from '../settlements/pages/overview/money-overview.page';
import { AuthService } from '../../../../core/services/merchants/auth.service';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'app-workspace-overview',
  imports: [MoneyOverviewPage, RouterLink],
  template: `
    <section class="w-full p-4 md:p-6 space-y-5">
      @if (auth.pendingInvitations().length) {
        <div role="status" class="pos-alert pos-alert--info items-center">
          <span>Bạn có {{ auth.pendingInvitations().length }} lời mời làm việc đang chờ xác nhận.</span>
          <a routerLink="/workspace-start" class="btn-sm btn-secondary no-underline shrink-0">Xem lời mời</a>
        </div>
      }
      @if (authorization.can(permissions.FINANCE.FINANCIAL_REPORT)) {
        <app-money-overview />
      } @else {
        <div class="pos-surface p-6 space-y-2">
          <h1 class="title-h2">Tổng quan</h1>
          <p class="body-small">Chọn chức năng được cấp quyền trong thanh điều hướng bên trái để bắt đầu làm việc.</p>
        </div>
      }
    </section>
  `,
})
export class OverView {
  readonly auth = inject(AuthService);
  readonly authorization = inject(AuthorizationFacade);
  readonly permissions = PERMISSIONS;
}
