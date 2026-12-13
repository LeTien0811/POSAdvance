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
    <section class="space-y-4">
      <h1 class="title-h2">Tổng quan</h1>
      @if (auth.pendingInvitations().length) {
        <a routerLink="/workspace-start">Bạn có {{ auth.pendingInvitations().length }} lời mời làm việc</a>
      }
      @if (authorization.can(permissions.FINANCE.FINANCIAL_REPORT)) {
        <app-money-overview />
      } @else {
        <p>Chọn chức năng được cấp quyền trong thanh điều hướng.</p>
      }
    </section>
  `,
})
export class OverView {
  readonly auth = inject(AuthService);
  readonly authorization = inject(AuthorizationFacade);
  readonly permissions = PERMISSIONS;
}
