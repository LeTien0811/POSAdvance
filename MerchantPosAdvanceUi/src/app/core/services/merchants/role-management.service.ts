import { Injectable, inject } from '@angular/core';
import { HttpHeaders } from '@angular/common/http';
import { Observable, forkJoin, of, switchMap, map } from 'rxjs';
import { ApiService } from '../systems/api.service';
import { BackendPage, BusinessRoleDefinition, SystemPermission, RoleCommand, AssignableRole, RoleAudit, StaffAccess, MerchantAssignmentFacts, ApprovalPending } from '../../models/staff-access.model';
@Injectable({providedIn: 'root'})
export class RoleManagementService {
  private readonly api = inject(ApiService);
  roles(page = 0, size = 20, keyword = '') { return this.api.get<BackendPage<BusinessRoleDefinition>>('/api/v1/business-roles', {page, size, keyword}); }
  detail(id: string) { return this.api.get<BusinessRoleDefinition>(`/api/v1/business-roles/${encodeURIComponent(id)}`); }
  catalog(): Observable<SystemPermission[]> {
    return this.api.get<BackendPage<SystemPermission>>('/api/v1/permissions', {page: 0, size: 100}).pipe(switchMap(first => {
      if(first.totalPages <= 1) return of(first.content);
      return forkJoin(Array.from({length: first.totalPages - 1}, (_, i) => this.api.get<BackendPage<SystemPermission>>('/api/v1/permissions', {page: i + 1, size: 100})))
        .pipe(map(pages => [...first.content, ...pages.flatMap(page => page.content)]));
    }));
  }
  create(command: RoleCommand) { return this.api.post<BusinessRoleDefinition>('/api/v1/business-roles', command); }
  update(id: string, command: RoleCommand) { return this.api.put<BusinessRoleDefinition>(`/api/v1/business-roles/${encodeURIComponent(id)}`, command); }
  status(role: BusinessRoleDefinition, status: 'ACTIVE' | 'INACTIVE') { return this.api.patch<BusinessRoleDefinition>(`/api/v1/business-roles/${encodeURIComponent(role.roleId)}/status?version=${role.version}&status=${status}`, {}); }
  transfer(role: BusinessRoleDefinition, targetMembershipId: string, reason: string) { return this.api.put<BusinessRoleDefinition>(`/api/v1/business-roles/${encodeURIComponent(role.roleId)}/stewardship`, {version: role.version, targetMembershipId, reason}); }
  history(id: string, page: number, size: number) { return this.api.get<BackendPage<RoleAudit>>(`/api/v1/business-roles/${encodeURIComponent(id)}/history`, {page, size}); }
  assignable() { return this.api.get<AssignableRole[]>('/api/v1/membership-roles/assignable'); }
  staffAccess(id: string) { return this.api.get<StaffAccess>(`/api/v1/membership-roles/staff/${encodeURIComponent(id)}/effective-permissions`); }
  assignmentFacts(id: string) {
    return this.api.get<{data: BackendPage<MerchantAssignmentFacts>}>('/api/v1/memberships/assignments',
      {memberShipId: id, size: 2}).pipe(map(response => {
        const matches = response.data.content.filter(row => row.merchantMembershipId === id);
        return matches.length === 1 ? matches[0] : null;
      }));
  }
  private requestKey(key: string = crypto.randomUUID()) {
    return new HttpHeaders().set('Idempotency-Key', key);
  }
  addRoles(id: string, roleIds: string[], version: number, storeId?: string) {
    return this.api.post<ApprovalPending | null>(`/api/v1/membership-roles/staff/${encodeURIComponent(id)}/roles`,
      {roleIds: [...new Set(roleIds)], version, storeId}, this.requestKey());
  }
  terminateStaff(id: string, assignmentVersion: number, reason: string, key: string) {
    return this.api.post<ApprovalPending | null>(`/api/v1/memberships/${encodeURIComponent(id)}/assignment/terminate`,
      {assignmentVersion, reason}, this.requestKey(key));
  }
  replaceRoles(id: string, roleIds: string[], version: number, storeId?: string) {
    return this.api.put<ApprovalPending | null>(`/api/v1/membership-roles/staff/${encodeURIComponent(id)}/roles`,
      {roleIds: [...new Set(roleIds)], version, storeId}, this.requestKey());
  }
  revokeRole(id: string, roleId: string, version: number) { return this.api.delete(`/api/v1/membership-roles/staff/${encodeURIComponent(id)}/roles/${encodeURIComponent(roleId)}?version=${version}`, this.requestKey()); }
  staffHistory(id: string, page: number, size: number) { return this.api.get<BackendPage<RoleAudit>>(`/api/v1/membership-roles/staff/${encodeURIComponent(id)}/history`, {page, size}); }
  changeStores(id: string, storeIds: string[], version: number, reason: string) { return this.api.put<ApprovalPending | null>(`/api/v1/memberships/${encodeURIComponent(id)}/stores`,
    {storeIds: [...new Set(storeIds)], version, reason}, this.requestKey()); }
}
