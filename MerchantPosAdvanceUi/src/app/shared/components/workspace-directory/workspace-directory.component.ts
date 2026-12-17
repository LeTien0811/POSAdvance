import { ChangeDetectionStrategy, Component, DestroyRef, EventEmitter, Output, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';
import { SkeletonModule } from 'primeng/skeleton';
import { AuthService } from '../../../core/services/merchants/auth.service';
import { AuthorizationFacade } from '../../../core/authorization/authorization.facade';
import { WorkspaceAuthorization } from '../../../core/authorization/authorization.model';
import { AppModalComponent } from '../app-modal/app-modal.component';

@Component({
  selector: 'app-workspace-directory', standalone: true,
  imports: [FormsModule, SkeletonModule, AppModalComponent],
  templateUrl: './workspace-directory.component.html',
  styleUrl: './workspace-directory.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class WorkspaceDirectoryComponent {
  readonly auth = inject(AuthService);
  readonly authorization = inject(AuthorizationFacade);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  @Output() selected = new EventEmitter<void>();
  readonly query = signal('');
  readonly expanded = signal<string | null>(null);
  readonly directory = signal<Record<string, WorkspaceAuthorization>>({});
  readonly loading = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  readonly switching = signal(false);
  readonly pending = signal<{ merchantId: string; storeId?: string } | null>(null);
  readonly choices = computed(() => {
    const query = this.query().trim().toLocaleLowerCase('vi');
    return this.auth.merchantChoices().filter(m => !query || m.displayName.toLocaleLowerCase('vi').includes(query)
      || this.directory()[m.merchantId]?.stores.some(s => s.storeName.toLocaleLowerCase('vi').includes(query)));
  });

  expand(merchantId: string): void {
    if (this.loading() || this.switching()) return;
    this.expanded.set(merchantId); this.loading.set(merchantId); this.error.set(null);
    this.authorization.directoryContext(merchantId).pipe(
      finalize(() => this.loading.set(null)), takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: value => {
        if (value.merchantId !== merchantId || !Array.isArray(value.stores)) {
          this.error.set('Không thể xác minh danh sách cửa hàng.'); return;
        }
        this.directory.update(current => ({ ...current, [merchantId]: value }));
      },
      error: () => {
        this.directory.update(current => { const next = { ...current }; delete next[merchantId]; return next; });
        this.error.set('Không thể tải quyền truy cập cửa hàng. Hãy thử lại.');
      },
    });
  }

  choose(merchantId: string, storeId?: string): void {
    if (this.switching()) return;
    this.pending.set({ merchantId, storeId });
    if (this.auth.isBusiness() || !!this.auth.groupInfo?.()) this.confirm();
  }

  enterGroupWorkspace(): void {
    if (this.switching()) return;
    this.auth.enterGroupSpace();
    this.authorization.invalidate();
    this.selected.emit();
    void this.router.navigateByUrl('/dashboard/workspace');
  }

  chooseBusiness(): void {
    if (this.switching()) return;
    this.auth.selectBusiness();
    this.selected.emit();
    void this.router.navigateByUrl('/dashboard/business');
  }

  confirm(): void {
    const target = this.pending();
    if (!target || this.switching()) return;
    this.pending.set(null); this.switching.set(true); this.error.set(null);
    this.authorization.activateWorkspace(target.merchantId, target.storeId).pipe(
      finalize(() => this.switching.set(false)), takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: snapshot => {
        if (!snapshot) { this.error.set('Quyền truy cập đã thay đổi hoặc không thể xác minh. Hãy chọn lại.'); return; }
        this.selected.emit();
        void this.router.navigateByUrl(this.authorization.landingRoute());
      },
      error: () => this.error.set('Không thể chuyển không gian làm việc. Hãy thử lại.'),
    });
  }
}
