import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/services/merchants/auth.service';

@Component({
  selector: 'app-workspace-start',
  standalone: true,
  imports: [DatePipe, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <main class="min-h-screen flex items-center justify-center p-4 sm:p-6 bg-greyScale-25">
      <section class="pos-surface max-w-xl w-full p-6 sm:p-8 space-y-5">
        <p class="text-xs font-medium text-greyScale-500">POS Advance</p>

        @if (loading()) {
          <div role="status" aria-live="polite" class="flex items-center gap-3 py-4 text-sm text-greyScale-600">
            <i class="pi pi-spin pi-spinner text-primary-300" aria-hidden="true"></i>
            <span>Đang kiểm tra phiên làm việc...</span>
          </div>
        } @else if (unauthenticated()) {
          <h1 class="title-h2">Đăng nhập để tiếp tục</h1>
          <p class="body-small leading-relaxed">
            Phiên làm việc chưa được xác thực hoặc đã hết hạn. Vui lòng đăng nhập qua cổng xác thực tập trung POS Advance.
          </p>
          <div class="flex flex-wrap gap-3">
            <button type="button" class="btn-md btn-primary" (click)="login()">Đăng nhập POS Advance</button>
            <a routerLink="/" class="btn-md btn-secondary no-underline">Về trang chủ</a>
          </div>
        } @else if (error()) {
          <div role="alert" class="pos-alert pos-alert--error">
            <span>{{ error() }}</span>
          </div>
          <div class="flex flex-wrap gap-3">
            <button type="button" class="btn-md btn-primary" (click)="refresh()">Thử lại</button>
            <button type="button" class="btn-md btn-secondary" (click)="login()">Đăng nhập lại</button>
          </div>
        } @else if (auth.sessionStatus() === 'ACCOUNT_RESTRICTED') {
          <h1 class="title-h2">Tài khoản chưa thể làm việc</h1>
          <p class="body-small leading-relaxed">{{ auth.sessionMessage() || 'Vui lòng liên hệ người quản lý để kiểm tra tài khoản.' }}</p>
          <div class="flex flex-wrap gap-3">
            <button type="button" class="btn-md btn-secondary" (click)="refresh()">Kiểm tra lại</button>
          </div>
        } @else if (auth.pendingInvitations().length) {
          <h1 class="title-h2">Lời mời làm việc</h1>
          <p class="body-small leading-relaxed">Hãy mở liên kết trong email mời để xem chi tiết, chấp nhận hoặc từ chối.</p>
          <ul class="divide-y divide-greyScale-100 border border-greyScale-100 rounded-lg bg-greyScale-25 m-0 p-0 list-none">
            @for (invitation of auth.pendingInvitations(); track invitation.invitationId) {
              <li class="px-4 py-3 text-sm text-greyScale-800 flex flex-wrap items-center justify-between gap-2">
                <span class="font-medium">{{ invitation.targetDomain === 'STORE' ? 'Lời mời cửa hàng' : 'Lời mời doanh nghiệp' }}</span>
                <span class="text-xs text-greyScale-500 font-mono tabular-nums">Hết hạn {{ invitation.expiresAt | date:'dd/MM/yyyy HH:mm' }}</span>
              </li>
            }
          </ul>
          <div class="flex flex-wrap gap-3">
            @if (auth.sessionStatus() === 'WORKSPACE_READY') {
              <a routerLink="/dashboard/workspace" class="btn-md btn-primary no-underline">Về trang làm việc</a>
            }
            <button type="button" class="btn-md btn-secondary" (click)="refresh()">Kiểm tra lại</button>
          </div>
        } @else if (auth.sessionStatus() === 'WORKING_PENDING') {
          <h1 class="title-h2">Công việc chưa được kích hoạt</h1>
          <p class="body-small">Phân công công việc của bạn đang chờ kích hoạt từ quản trị viên.</p>
          <div class="flex flex-wrap gap-3">
            <button type="button" class="btn-md btn-secondary" (click)="refresh()">Kiểm tra lại</button>
          </div>
        } @else if (auth.sessionStatus() === 'SETUP_AVAILABLE') {
          <h1 class="title-h2">Bạn chưa có công việc hoặc lời mời</h1>
          <p class="body-small leading-relaxed">
            Bạn có thể khởi tạo tổ chức mới theo mô hình Group &rarr; Doanh nghiệp &rarr; Cửa hàng đầu tiên.
          </p>
          <div class="flex flex-wrap gap-3">
            <a routerLink="/setup-wizard" class="btn-md btn-primary no-underline">Khởi tạo tổ chức (Group-first)</a>
          </div>
        } @else if (auth.sessionStatus() === 'WORKSPACE_READY') {
          <h1 class="title-h2">Không gian làm việc sẵn sàng</h1>
          <div class="flex flex-wrap gap-3">
            <a routerLink="/dashboard/workspace" class="btn-md btn-primary no-underline">Về trang làm việc</a>
          </div>
        } @else {
          <h1 class="title-h2">Chưa xác định được phiên làm việc</h1>
          <p class="body-small leading-relaxed">Hãy thử kiểm tra lại phiên hoặc đăng nhập lại vào POS Advance.</p>
          <div class="flex flex-wrap gap-3">
            <button type="button" class="btn-md btn-primary" (click)="login()">Đăng nhập POS Advance</button>
            <button type="button" class="btn-md btn-secondary" (click)="refresh()">Kiểm tra lại</button>
          </div>
        }

        @if (!unauthenticated() && auth.sessionStatus()) {
          <div class="pt-4 border-t border-greyScale-100">
            <button type="button" class="btn-sm btn-tertiary" (click)="auth.logout()">Đăng xuất</button>
          </div>
        }
      </section>
    </main>
  `,
})
export class WorkspaceStartPage {
  readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  readonly loading = signal(false);
  readonly error = signal('');
  readonly unauthenticated = signal(false);

  constructor() {
    if (!this.auth.sessionStatus()) this.refresh();
    else this.redirectValidContext();
  }

  login(): void {
    if (typeof window !== 'undefined') {
      window.location.assign('/oauth2/authorization/keycloak');
    }
  }

  /** DEC-QA-UI-09: context hợp lệ vào Dashboard Shell; trang này chỉ giữ onboarding/restricted/pending. */
  private redirectValidContext(): void {
    const status = this.auth.sessionStatus();
    if (
      (status === 'WORKSPACE_READY' || status === 'GROUP_WORKSPACE_READY') &&
      this.auth.pendingInvitations().length === 0
    ) {
      void this.router.navigateByUrl('/dashboard/workspace', { replaceUrl: true });
    }
  }

  refresh(): void {
    if (this.loading()) return;
    this.loading.set(true);
    this.error.set('');
    this.unauthenticated.set(false);
    this.auth.verifySession().subscribe({
      next: () => {
        this.loading.set(false);
        this.redirectValidContext();
      },
      error: (error) => {
        this.loading.set(false);
        if (error?.status === 401) {
          this.unauthenticated.set(true);
          return;
        }
        if (
          error?.status === 403 &&
          (error?.error?.message === 'EMAIL_NOT_VERIFIED' ||
            error?.error?.message === 'EMAIL_VERIFICATION_REQUIRED')
        ) {
          this.router.navigate(['/verify-email']);
          return;
        }
        if (error?.status === 403) {
          this.router.navigate(['/forbidden']);
          return;
        }
        this.error.set('Không thể kiểm tra phiên làm việc. Vui lòng thử lại.');
      },
    });
  }
}
