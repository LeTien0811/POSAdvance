import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  inject,
  signal,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { ActivatedRoute, Router } from '@angular/router';
import { finalize, of, switchMap, tap, Observable } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { StaffInvitationService, StoreInvitationView } from '../../core/services/merchants/staff-invitation.service';
import { AuthService } from '../../core/services/merchants/auth.service';
import { StaffInvitation } from '../../core/models/staff-access.model';
@Component({
  selector: 'app-invitation-accept',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './staff-invitation-accept.page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StaffInvitationAcceptPage {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly service = inject(StaffInvitationService);
  private readonly auth = inject(AuthService);
  private readonly destroy = inject(DestroyRef);
  readonly invitation = signal<StaffInvitation | StoreInvitationView | null>(null);
  readonly error = signal<string | null>(null);
  readonly loading = signal(false);
  readonly busy = signal(false);
  readonly id = this.route.snapshot.paramMap.get('id') ?? '';
  readonly nativeStore = this.route.snapshot.data['nativeStore'] === true;
  private readonly storageKey = this.nativeStore
    ? 'finpos_pending_store_invitation'
    : 'finpos_pending_invitation';
  private token = '';
  readonly actionable = computed(
    () =>
      this.invitation()?.status === 'PENDING' &&
      this.invitation()?.responseSupported === true &&
      Date.parse(this.invitation()!.expiresAt) > Date.now(),
  );
  readonly pendingUnavailable = computed(
    () => this.invitation()?.status === 'PENDING' && this.invitation()?.responseSupported !== true &&
      Date.parse(this.invitation()!.expiresAt) > Date.now(),
  );
  readonly declineAvailable = computed(() => {
    const invitation = this.invitation();
    return invitation?.status === 'PENDING' && Date.parse(invitation.expiresAt) > Date.now()
      && (invitation.responseSupported === true || ('declineSupported' in invitation && invitation.declineSupported === true));
  });

  constructor() {
    const fragment = new URLSearchParams(this.route.snapshot.fragment ?? '');
    const supplied = fragment.get('token');
    try {
      if (supplied) {
        this.token = supplied;
        sessionStorage.setItem(
          this.storageKey,
          JSON.stringify({ id: this.id, token: supplied }),
        );
        window.history.replaceState(null, '', window.location.pathname);
      } else {
        const saved = JSON.parse(sessionStorage.getItem(this.storageKey) ?? 'null');
        if (saved?.id === this.id) this.token = saved.token;
      }
    } catch {
      this.error.set('Không thể giữ link xác nhận trong phiên trình duyệt. Mở lại link từ email.');
    }
    if (this.token) this.inspect();
    else this.error.set('Link lời mời thiếu token. Vui lòng mở lại link trong email.');
  }

  merchantInvitation() {
    const invitation = this.invitation();
    return invitation && 'storeIds' in invitation ? invitation : null;
  }

  private respond(action: 'inspect' | 'accept' | 'decline'): Observable<StaffInvitation | StoreInvitationView> {
    if (this.nativeStore) {
      return this.service.respondToStoreInvitation(this.id, this.token, action);
    }
    return this.service[action](this.id, this.token);
  }

  inspect() {
    if (!this.token || this.loading()) return;
    this.loading.set(true);
    this.error.set(null);
    this.respond('inspect')
      .pipe(
        finalize(() => this.loading.set(false)),
        takeUntilDestroyed(this.destroy),
      )
      .subscribe({
        next: (invitation) => this.invitation.set(invitation),
        error: (error) =>
          this.error.set(
            error?.message ?? 'Không thể xác minh lời mời. Đăng nhập bằng đúng email đã xác minh.',
          ),
      });
  }

  accept() {
    if (!this.actionable() || this.busy()) return;
    this.busy.set(true);
    this.error.set(null);
    this.respond('accept')
      .pipe(
        tap((invitation) => this.invitation.set(invitation)),
        switchMap((invitation) => {
          if (this.nativeStore) return of(null);
          return this.auth.verifySession()
            .pipe(tap(() => this.auth.selectMerchant(invitation.merchantId)));
        }),
        finalize(() => this.busy.set(false)),
        takeUntilDestroyed(this.destroy),
      )
      .subscribe({
        next: () => {
          sessionStorage.removeItem(this.storageKey);
          if (!this.nativeStore) this.router.navigate(['/dashboard']);
        },
        error: (error) =>
          this.error.set(
            error?.message ?? 'Không thể Accept. Người mời có thể cần xác nhận lại Role/version.',
          ),
      });
  }

  decline() {
    if (!this.declineAvailable() || this.busy()) return;
    this.busy.set(true);
    this.respond('decline')
      .pipe(
        finalize(() => this.busy.set(false)),
        takeUntilDestroyed(this.destroy),
      )
      .subscribe({
        next: (invitation) => {
          this.invitation.set(invitation);
          sessionStorage.removeItem(this.storageKey);
        },
        error: (error) => this.error.set(error?.message ?? 'Không thể từ chối lời mời.'),
      });
  }

  login() {
    window.location.href = '/oauth2/authorization/keycloak';
  }
}
