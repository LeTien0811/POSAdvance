import { Injectable, inject } from '@angular/core';
import { HttpHeaders } from '@angular/common/http';
import { ApiService } from '../systems/api.service';
import { BackendPage, StaffInvitation, InviteStaffCommand, ApprovalPending } from '../../models/staff-access.model';
export interface StoreInvitationView {
  id: string;
  storeId: string;
  merchantId: string;
  status: string;
  expiresAt: string;
  acceptedMembershipId: string | null;
  version: number;
  responseSupported?: boolean;
  declineSupported?: boolean;
  email?: string;
  firstName?: string;
  lastName?: string;
}

export interface ApprovalRow {
  requestId: string;
  type: string;
  version: number;
  status: string;
  createdAt: string;
}

export interface ApprovalDetail {
  requestId: string;
  commandType: string;
  status: string;
  version: number;
  proposal: unknown;
}

export interface InvitationRoleCandidate {
  roleId: string;
  name: string;
  roleScope: 'MERCHANT' | 'STORE';
  version: number;
}

export interface InvitationCandidates {
  timeZoneId: string;
  roles: InvitationRoleCandidate[];
}

export interface InvitationTerm {
  workingStart: string;
  workingEnd?: string;
  timeZoneId: string;
}

@Injectable({providedIn: 'root'})
export class StaffInvitationService {
  private readonly api = inject(ApiService);
  list(page: number, size: number) { return this.api.get<BackendPage<StaffInvitation>>('/api/v1/staff-invitations', {page, size}); }
  roleCandidates(scope: 'MERCHANT' | 'STORE', storeId?: string) {
    return this.api.get<InvitationCandidates>('/api/v1/staff-invitations/role-candidates', { scope, storeId });
  }

  create(command: InviteStaffCommand & InvitationTerm, key: string) { return this.api.post<StaffInvitation | ApprovalPending>('/api/v1/staff-invitations',
      {...command, roleIds: [...new Set(command.roleIds)], storeIds: [...new Set(command.storeIds)]},
      new HttpHeaders().set('Idempotency-Key', key)); }
  revoke(invitation: StaffInvitation) { return this.api.post<StaffInvitation>(`/api/v1/staff-invitations/${encodeURIComponent(invitation.invitationId)}/revoke?version=${invitation.version}`, {}); }
  reissue(invitation: StaffInvitation) { return this.api.post<StaffInvitation>(`/api/v1/staff-invitations/${encodeURIComponent(invitation.invitationId)}/reissue?version=${invitation.version}`, {}); }
  listStore(storeId: string, page: number, size: number) {
    return this.api.get<BackendPage<StoreInvitationView>>(this.storeUrl(storeId), { page, size });
  }

  createStore(storeId: string, command: Pick<InviteStaffCommand, 'email' | 'firstName' | 'lastName' | 'roleIds'> & InvitationTerm, key: string) {
    return this.api.post<StoreInvitationView | ApprovalPending>(
      this.storeUrl(storeId), command, new HttpHeaders().set('Idempotency-Key', key),
    );
  }

  changeStoreInvitation(invitation: StoreInvitationView, action: 'reissue' | 'revoke') {
    return this.api.post<StoreInvitationView>(
      `${this.storeUrl(invitation.storeId)}/${encodeURIComponent(invitation.id)}/${action}?version=${invitation.version}`, {},
    );
  }

  approvalInbox(page: number, size: number) {
    return this.api.get<ApprovalRow[]>('/api/v1/approvals/inbox', { page, size });
  }

  approvalDetail(id: string) {
    return this.api.get<ApprovalDetail>(`/api/v1/approvals/requests/${encodeURIComponent(id)}`);
  }

  decide(id: string, version: number, approve: boolean, reason: string) {
    return this.api.post<{ requestId: string; status: string }>(
      `/api/v1/approvals/requests/${encodeURIComponent(id)}/decision`, { version, approve, reason },
    );
  }

  private storeUrl(storeId: string): string {
    return `/api/v1/store-invitations/stores/${encodeURIComponent(storeId)}`;
  }

  respondToStoreInvitation(id: string, token: string, action: 'inspect' | 'accept' | 'decline') {
    return this.api.post<StoreInvitationView>(
      `/api/v1/store-invitations/${encodeURIComponent(id)}/${action}`,
      {token},
    );
  }

  inspect(id: string, token: string) { return this.api.post<StaffInvitation>(`/api/v1/staff-invitations/${encodeURIComponent(id)}/inspect`, {token}); }
  accept(id: string, token: string) { return this.api.post<StaffInvitation>(`/api/v1/staff-invitations/${encodeURIComponent(id)}/accept`, {token}); }
  decline(id: string, token: string) { return this.api.post<StaffInvitation>(`/api/v1/staff-invitations/${encodeURIComponent(id)}/decline`, {token}); }
}
