import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { finalize } from 'rxjs/operators';
import { AuthService } from '../../core/services/merchants/auth.service';
import { ApiService } from '../../core/services/systems/api.service';

@Component({
  selector: 'app-verify-email',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <main class="min-h-screen flex items-center justify-center p-4 sm:p-6 bg-greyScale-25">
      <section class="pos-surface max-w-xl w-full p-6 sm:p-8 space-y-5">
        <div class="space-y-1">
          <p class="text-xs font-medium text-greyScale-500">POS Advance</p>
          <h1 class="title-h2">Bạn chưa xác thực email</h1>
        </div>
        <div class="space-y-2 text-sm text-greyScale-600 leading-relaxed">
          <p>Vui lòng mở email xác minh để tiếp tục sử dụng POS Advance.</p>
          <p>Nếu liên kết đã hết hạn, bạn có thể yêu cầu gửi lại email xác minh mới.</p>
        </div>
        @if (message()) {
          <div role="status" aria-live="polite" class="pos-alert pos-alert--info">
            <span>{{ message() }}</span>
          </div>
        }
        <div class="flex flex-wrap items-center gap-3 pt-2">
          <button type="button" class="btn-md btn-primary" [disabled]="sending()" (click)="resend()">
            {{ sending() ? 'Đang gửi...' : 'Gửi lại email' }}
          </button>
          <button type="button" class="btn-md btn-secondary" (click)="retry()">Tôi đã xác minh</button>
          <button type="button" class="btn-md btn-tertiary" (click)="logout()">Đăng xuất</button>
        </div>
        <p class="text-xs text-greyScale-500 pt-3 border-t border-greyScale-100">
          Sau khi xác minh, bạn có thể cần đăng xuất và đăng nhập lại để cập nhật phiên làm việc.
        </p>
      </section>
    </main>
  `,
})

export class VerifyEmailPage {
  private readonly api = inject(ApiService);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  readonly sending = signal(false);
  readonly message = signal('');

  resend(): void {
    if (this.sending()) return;
    
    this.sending.set(true);
    this.message.set('');
    this.api.post<void>('/api/v1/email-verification/resend', {})
      .pipe(finalize(() => this.sending.set(false)))
      .subscribe({
        next: () => this.message.set('Đã gửi email xác minh. Vui lòng kiểm tra hộp thư.'),
        error: (error) => this.message.set(error?.error?.message === 'EMAIL_ALREADY_VERIFIED'
          ? 'Email đã được xác minh. Hãy đăng xuất và đăng nhập lại.'
          : 'Không thể gửi email xác minh. Vui lòng thử lại sau.'),
      });
  }

  retry(): void { this.router.navigateByUrl('/dashboard'); }
  logout(): void { this.auth.logout(); }
}
