import { Component, ChangeDetectionStrategy, DestroyRef, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { HttpHeaders } from '@angular/common/http';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { TableModule } from 'primeng/table';
import { finalize } from 'rxjs';
import { ApiService } from '../../core/services/systems/api.service';
import { BackendPage } from '../../core/models/staff-access.model';
import { StoreInvitationView } from '../../core/services/merchants/staff-invitation.service';

interface StoreWorkspace {
  merchantId: string;
  storeId: string;
  storeName: string;
  membershipId: string;
  membershipDomain: 'STORE';
}

interface StoreMember {
  firstName: string;
  lastName: string;
  status: string;
}

@Component({
  selector: 'app-native-store-workspace',
  imports: [DatePipe, TableModule],
  templateUrl: './native-store-workspace.page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NativeStoreWorkspacePage {
  private readonly api = inject(ApiService);
  private readonly destroy = inject(DestroyRef);
  readonly workspaces = signal<StoreWorkspace[]>([]);
  readonly selected = signal<StoreWorkspace | null>(null);
  readonly invitations = signal<BackendPage<StoreInvitationView> | null>(null);
  readonly members = signal<BackendPage<StoreMember> | null>(null);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly notice = signal('');

  constructor() {
    this.busy.set(true);
    this.api.get<StoreWorkspace[]>('/api/v1/memberships/workspaces/stores')
      .pipe(finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroy))
      .subscribe({
        next: (rows) => this.workspaces.set(rows),
        error: () => this.error.set('Không tải được workspace cửa hàng.'),
      });
  }

  select(workspace: StoreWorkspace): void {
    if (this.busy()) return;
    this.selected.set(workspace);
    this.invitations.set(null);
    this.members.set(null);
    this.error.set('');
    this.notice.set('');
  }

  private headers(workspace: StoreWorkspace): HttpHeaders {
    return new HttpHeaders({
      'X-Membership-Domain': workspace.membershipDomain,
      'X-Membership-Id': workspace.membershipId,
      'X-Merchant-Id': workspace.merchantId,
      'X-Store-Id': workspace.storeId,
    });
  }

  loadInvitations(page = 0): void {
    const workspace = this.selected();
    if (!workspace || this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.api.get<BackendPage<StoreInvitationView>>(
      `/api/v1/store-invitations/stores/${encodeURIComponent(workspace.storeId)}`,
      { page, size: 20 }, this.headers(workspace),
    ).pipe(finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroy))
      .subscribe({
        next: (result) => this.invitations.set(result),
        error: () => this.error.set('Không thể xem lời mời trong workspace này.'),
      });
  }

  loadMembers(page = 0): void {
    const workspace = this.selected();
    if (!workspace || this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.api.get<BackendPage<StoreMember>>(
      `/api/v1/stores/${encodeURIComponent(workspace.storeId)}/memberships`,
      { page, size: 20 }, this.headers(workspace),
    ).pipe(finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroy))
      .subscribe({
        next: (result) => this.members.set(result),
        error: () => this.error.set('Không thể xem thành viên trong workspace này.'),
      });
  }

  canReissue(invitation: StoreInvitationView): boolean {
    return invitation.status !== 'ACCEPTED'
      && (invitation.status !== 'PENDING' || Date.parse(invitation.expiresAt) <= Date.now());
  }

  reissue(invitation: StoreInvitationView): void {
    const workspace = this.selected();
    if (!workspace || this.busy() || invitation.storeId !== workspace.storeId
      || invitation.merchantId !== workspace.merchantId || !this.canReissue(invitation)) return;
    this.busy.set(true);
    this.error.set('');
    this.notice.set('');
    const storeId = encodeURIComponent(workspace.storeId);
    const invitationId = encodeURIComponent(invitation.id);
    this.api.post<StoreInvitationView>(
      `/api/v1/store-invitations/stores/${storeId}/${invitationId}/reissue?version=${invitation.version}`,
      {}, this.headers(workspace),
    ).pipe(finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroy))
      .subscribe({
        next: (updated) => {
          this.invitations.update((page) => page && ({
            ...page,
            content: page.content.map((row) => row.id === updated.id ? updated : row),
          }));
          this.notice.set('Đã xếp hàng gửi lại lời mời.');
        },
        error: (error) => this.error.set(error?.message ?? 'Không thể gửi lại lời mời.'),
      });
  }
}
