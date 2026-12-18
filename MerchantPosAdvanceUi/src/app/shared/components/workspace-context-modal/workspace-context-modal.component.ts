import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Router } from '@angular/router';
import { AuthorizationFacade } from '../../../core/authorization/authorization.facade';
import { WorkspaceContextModalService } from '../../../core/authorization/workspace-context-modal.service';
import { AuthService } from '../../../core/services/merchants/auth.service';
import { AppModalComponent } from '../app-modal/app-modal.component';

/** WC-03: modal xác thực lại khi ngữ cảnh workspace bị thu hồi/không hợp lệ. */
@Component({
  selector: 'app-workspace-context-modal',
  standalone: true,
  imports: [CommonModule, AppModalComponent],
  templateUrl: './workspace-context-modal.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class WorkspaceContextModalComponent {
  readonly modal = inject(WorkspaceContextModalService);
  private readonly authorization = inject(AuthorizationFacade);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  reload(): void {
    if (this.modal.loading()) return;
    this.modal.loading.set(true);
    this.modal.error.set(null);
    this.authorization.reloadWorkspaceContext().subscribe({
      next: (snapshot) => {
        this.modal.loading.set(false);
        if (!snapshot) {
          this.modal.error.set('Không thể xác thực lại ngữ cảnh. Vui lòng thử lại hoặc đăng xuất.');
          return;
        }
        this.modal.closeAndReset();
        void this.router.navigateByUrl(this.authorization.landingRoute());
      },
      error: () => {
        this.modal.loading.set(false);
        this.modal.error.set('Không thể xác thực lại ngữ cảnh. Vui lòng thử lại hoặc đăng xuất.');
      },
    });
  }

  logout(): void {
    this.modal.closeAndReset();
    this.auth.logout();
  }
}
