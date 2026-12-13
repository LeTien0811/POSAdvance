import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { Router, RouterLink } from '@angular/router';
import { GroupCapabilitySelectionComponent } from './group-capability-selection.component';
import { AuthService } from '../../core/services/merchants/auth.service';

@Component({
  selector: 'app-workspace-start',
  standalone: true,
  imports: [DatePipe, RouterLink, GroupCapabilitySelectionComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <main class="min-h-screen flex items-center justify-center p-6 bg-greyScale-25">
      <section class="max-w-xl w-full rounded-xl border bg-white p-8 space-y-4">
        @if (loading()) {
          <p>Đang kiểm tra phiên làm việc...</p>
        } @else if (error()) {
          <p role="alert">{{ error() }}</p>
          <button type="button" class="btn-md border" (click)="refresh()">Thử lại</button>
        } @else if (auth.sessionStatus() === 'ACCOUNT_RESTRICTED') {
          <h1 class="title-h2">Tài khoản chưa thể làm việc</h1>
          <p>{{ auth.sessionMessage() || 'Vui lòng liên hệ người quản lý để kiểm tra tài khoản.' }}</p>
          <button type="button" class="btn-md border" (click)="refresh()">Kiểm tra lại</button>
        } @else if (auth.pendingInvitations().length) {
          <h1 class="title-h2">Lời mời làm việc</h1>
          <p>Hãy mở liên kết trong email mời để xem chi tiết, chấp nhận hoặc từ chối.</p>
          <ul>
            @for (invitation of auth.pendingInvitations(); track invitation.invitationId) {
              <li>{{ invitation.targetDomain === 'STORE' ? 'Lời mời cửa hàng' : 'Lời mời doanh nghiệp' }} · Hết hạn {{ invitation.expiresAt | date:'dd/MM/yyyy HH:mm' }}</li>
            }
          </ul>
          <button type="button" class="btn-md border" (click)="refresh()">Kiểm tra lại</button>
          @if (auth.sessionStatus() === 'WORKSPACE_READY') {
            <a routerLink="/dashboard" class="btn-md border">Về trang làm việc</a>
          }
        } @else if (auth.groupWorkspace(); as group) {
          <h1 class="title-h2">{{ group.name }}</h1>
          <app-group-capability-selection [groupId]="group.id" />
          @for (choice of auth.merchantChoices(); track choice.merchantId) {
            <button type="button" class="btn-md border" (click)="openMerchant(choice.merchantId)">
              {{ choice.displayName }}
            </button>
          } @empty {
            <p>Group chưa có doanh nghiệp đang hoạt động.</p>
          }
          <button type="button" class="btn-md border" (click)="refresh()">Kiểm tra lại</button>
        } @else if (auth.sessionStatus() === 'WORKING_PENDING') {
          <h1 class="title-h2">Công việc chưa được kích hoạt</h1>
          <button type="button" class="btn-md border" (click)="refresh()">Kiểm tra lại</button>
        } @else if (auth.sessionStatus() === 'SETUP_AVAILABLE') {
          <h1 class="title-h2">Bạn chưa có công việc hoặc lời mời</h1>
          <p>Bạn có muốn tạo doanh nghiệp cho riêng mình không?</p>
          <a routerLink="/setup-wizard" class="btn-md bg-primary-300 text-white">Tạo doanh nghiệp</a>
        } @else if (auth.sessionStatus() === 'WORKSPACE_READY') {
          <h1 class="title-h2">Không có lời mời đang chờ</h1>
          <a routerLink="/dashboard" class="btn-md border">Về trang làm việc</a>
        } @else {
          <p>Không thể xác định trạng thái phiên làm việc.</p>
          <button type="button" class="btn-md border" (click)="refresh()">Thử lại</button>
        }
        <button type="button" class="btn-md border" (click)="auth.logout()">Đăng xuất</button>
      </section>
    </main>
  `,
})
export class WorkspaceStartPage {
  readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  readonly loading = signal(false);
  readonly error = signal('');

  constructor() {
    if (!this.auth.sessionStatus()) this.refresh();
  }

  openMerchant(merchantId: string): void {
    if (this.auth.selectMerchant(merchantId)) this.router.navigate(['/dashboard']);
  }

  refresh(): void {
    if (this.loading()) return;
    this.loading.set(true);
    this.error.set('');
    this.auth.verifySession().subscribe({
      next: () => this.loading.set(false),
      error: (error) => {
        this.loading.set(false);
        if (error?.status === 403 && (error?.error?.message === 'EMAIL_NOT_VERIFIED' ||
            error?.error?.message === 'EMAIL_VERIFICATION_REQUIRED')) {
          this.router.navigate(['/verify-email']);
          return;
        }
        this.error.set('Không thể kiểm tra phiên làm việc. Vui lòng thử lại.');
      },
    });
  }
}
