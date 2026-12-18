import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { environment } from '../../core/environment';

/**
 * Logic gọi API quản lý System Membership, tách riêng khỏi view.
 * Không lưu token trình duyệt: dùng Admin API đã được guard bảo vệ.
 */
export interface SystemMember {
  readonly id: string;
  readonly keycloakUserId: string;
  readonly membershipType: string;
  readonly status: string;
  readonly revision: number;
  readonly createdAt: string;
}
interface AdminContext {
  readonly membershipId: string;
  readonly membershipScope: string;
  readonly membershipType: string;
}
interface AvailableContexts {
  readonly contexts: readonly AdminContext[];
}
export const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
export const MEMBER_TYPES = ['SYSTEM_OPERATOR', 'SYSTEM_MANAGER', 'SYSTEM_AUDITOR', 'SYSTEM_ADMIN'] as const;
export type MemberType = typeof MEMBER_TYPES[number];
export type MemberOperation = 'create' | 'status' | 'assign' | 'revoke';

@Injectable({ providedIn: 'root' })
export class SystemMembersApi {
  private readonly http = inject(HttpClient);
  private readonly url = environment.backendUrl + '/api/v1/admin/platform/system-memberships';

  context(): Observable<string> {
    return this.http.get<AvailableContexts>(environment.backendUrl + '/api/v1/admin/available-contexts')
      .pipe(map(result => {
        const contexts = Array.isArray(result?.contexts)
          ? result.contexts.filter(c => c?.membershipScope === 'SYSTEM' && UUID_PATTERN.test(c.membershipId))
          : [];
        if (contexts.length !== 1) throw new Error('Không xác minh được một System context hợp lệ.');
        return contexts[0].membershipId;
      }));
  }

  private headers(actor: string): HttpHeaders {
    return new HttpHeaders({ 'X-Admin-Scope': 'SYSTEM', 'X-System-Membership-Id': actor });
  }
  list(actor: string): Observable<readonly SystemMember[]> {
    return this.http.get<readonly SystemMember[]>(this.url, { headers: this.headers(actor) }).pipe(
      map(rows => {
        if (!Array.isArray(rows) || rows.some(r => !r || !UUID_PATTERN.test(r.id)
          || typeof r.keycloakUserId !== 'string' || typeof r.revision !== 'number'
          || typeof r.status !== 'string' || typeof r.membershipType !== 'string')) {
          throw new Error('Backend trả danh sách membership không đúng hợp đồng.');
        }
        return rows;
      }),
    );
  }
  create(actor: string, keycloakUserId: string, membershipType: MemberType): Observable<SystemMember> {
    return this.http.post<SystemMember>(this.url, { keycloakUserId, membershipType }, { headers: this.headers(actor) });
  }
  status(actor: string, member: SystemMember, status: string, reason: string): Observable<SystemMember> {
    return this.http.patch<SystemMember>(this.url + '/' + encodeURIComponent(member.id) + '/status',
      { status, expectedRevision: member.revision, reason }, { headers: this.headers(actor) });
  }

  role(
    actor: string,
    member: SystemMember,
    action: 'assign' | 'revoke',
    roleCode: string,
    reason: string,
  ): Observable<void> {
    const url = `${this.url}/${encodeURIComponent(member.id)}/roles/${action}`;
    const body = { roleCode: roleCode.trim(), reason: reason.trim() };
    return this.http.post<void>(url, body, { headers: this.headers(actor) });
  }
}
