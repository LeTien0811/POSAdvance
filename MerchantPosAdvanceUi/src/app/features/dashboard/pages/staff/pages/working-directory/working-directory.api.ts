import { HttpContext, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { WORKSPACE_CONTEXT_TARGET } from '../../../../../../core/auth-http-context';
import { WorkspaceTarget } from '../../../../../../core/authorization/authorization.model';
import { BackendPage, capabilityLabel } from '../../../../../../core/models/staff-access.model';
import { ApiService } from '../../../../../../core/services/systems/api.service';
import { INCOMPLETE_PAGE_LOAD, collectAllPages } from '../role-management/role-management.api';

export { INCOMPLETE_PAGE_LOAD, collectAllPages };

/** Cấp tổ chức theo WorkingContext; dùng cho context, đích mời và cấp kỳ. */
export type WorkingScope = 'GROUP' | 'MERCHANT' | 'STORE';

/** Không gian làm việc hiện tại của tab (một computed contextType + id). */
export interface WorkspaceRef {
  readonly type: WorkingScope;
  readonly id: string;
}

/**
 * Một dòng danh bạ kỳ làm việc (commit 2 Backend). Backend tính sẵn nhãn
 * trạng thái kỳ, badge Membership tách riêng và cờ thao tác; FE chỉ hiển
 * thị, không tự suy quyền từ tên role hay trạng thái.
 */
export interface WorkingDirectoryEntry {
  workingId: string;
  memberId: string;
  displayName: string | null;
  email: string | null;
  phone: string | null;
  workingScope: WorkingScope;
  workingSpaceId: string;
  organizationName: string | null;
  memberType: string | null;
  roleId: string | null;
  roleName: string | null;
  roleCode: string | null;
  roleScope: string | null;
  workingStart: string;
  workingEnd: string | null;
  workingEndLabel: string;
  timeZoneId: string;
  workingStatus: string;
  effectiveStatus: string;
  effectiveStatusLabel: string;
  overdueWarning: boolean;
  memberStatus: string | null;
  memberStatusReason: string | null;
  memberStatusOrigin: string | null;
  suspendedUntil: string | null;
  membershipBadgeLabel: string | null;
  version: number;
  editable: boolean;
  canRenew: boolean;
  canSuspend: boolean;
  canActivateMember: boolean;
  canTerminate: boolean;
  canChangeRole: boolean;
  disabledReason: string | null;
}

/** Đơn gia hạn đang sống gắn với kỳ; FE gia hạn đầy đủ ở commit 5. */
export interface LiveRenewalView {
  renewalId: string;
  status: string;
  roleId: string | null;
  workingStart: string;
  workingEnd: string | null;
  timeZoneId: string;
  createdBy: string | null;
  version: number;
}

export interface WorkingHistoryView {
  historyId: string;
  workingId: string;
  workingScope: string;
  workingSpaceId: string;
  action: string;
  beforeSnapshot: string | null;
  afterSnapshot: string | null;
  changedBy: string | null;
  changedAt: string;
  reason: string | null;
}

export interface WorkingDetail {
  entry: WorkingDirectoryEntry;
  history: WorkingHistoryView[];
  liveRenewal: LiveRenewalView | null;
}

/** Role ứng viên Phương án A: role không gán được vẫn hiện kèm lý do. */
export interface RoleCandidateView {
  roleId: string;
  name: string;
  roleScope: string;
  version: number;
  assignable: boolean;
  disabledReason: string | null;
}

export interface InvitationCandidates {
  targetScope: WorkingScope;
  targetId: string;
  timeZoneId: string;
  roles: RoleCandidateView[];
}

/** Lời mời theo WorkingContext: đúng một roleId, phone tùy chọn. */
export interface CreateInvitationCommand {
  targetScope: WorkingScope;
  targetId: string;
  firstName: string;
  lastName: string;
  email: string;
  phone?: string;
  roleId: string;
  workingStart: string;
  workingEnd?: string;
  timeZoneId: string;
}

export interface InvitationResult {
  invitationId: string;
  targetScope: WorkingScope;
  targetId: string;
  merchantId: string | null;
  status: string;
  expiresAt: string | null;
  version: number;
  roleId: string;
  email: string;
  phone: string | null;
  workingStart: string;
  workingEnd: string | null;
  timeZoneId: string;
}

export interface DirectoryQuery {
  level: WorkingScope | '';
  childSpaceId: string;
  keyword: string;
  status: string;
  page: number;
  size: number;
}

export interface PageResult<T> {
  rows: T[];
  total: number;
}

/** Nhãn tiếng Việt cho cấp tổ chức. */
export function scopeLabel(scope?: string | null): string {
  switch (scope) {
    case 'GROUP': return 'Nhóm doanh nghiệp';
    case 'MERCHANT': return 'Doanh nghiệp';
    case 'STORE': return 'Cửa hàng';
    default: return scope ?? '—';
  }
}

/** Nhãn trạng thái kỳ; ưu tiên nhãn Backend, fallback theo mã hiệu lực. */
export function workingStatusLabel(entry: Pick<WorkingDirectoryEntry, 'effectiveStatus' | 'effectiveStatusLabel'>): string {
  if (entry.effectiveStatusLabel) return entry.effectiveStatusLabel;
  switch (entry.effectiveStatus) {
    case 'PENDING': return 'Sắp bắt đầu';
    case 'WORKING': return 'Đang làm việc';
    case 'INACTIVE': return 'Đã kết thúc';
    default: return entry.effectiveStatus || 'Không rõ';
  }
}

/** Nhãn kết quả mời: auto-approval đã gửi khác chờ duyệt maker-checker. */
export function invitationStatusLabel(status?: string | null): string {
  switch (status) {
    case 'PENDING': return 'Đã gửi lời mời (tự duyệt), đang chờ người nhận chấp nhận.';
    case 'PENDING_APPROVAL': return 'Đã tạo yêu cầu mời, đang chờ người duyệt khác phê duyệt (maker-checker).';
    case 'ACCEPTED': return 'Người nhận đã chấp nhận lời mời.';
    case 'DECLINED': return 'Người nhận đã từ chối lời mời.';
    case 'REVOKED': return 'Lời mời đã bị thu hồi.';
    case 'EXPIRED': return 'Lời mời đã hết hạn.';
    default: return status ? `Trạng thái lời mời: ${status}.` : 'Đã xử lý lời mời.';
  }
}

/** Nhãn đơn gia hạn đang sống (hiển thị; thao tác gia hạn ở commit 5). */
export function renewalStatusLabel(status?: string | null): string {
  switch (status) {
    case 'DRAFT': return 'Nháp';
    case 'PENDING_SIGNATURE': return 'Chờ thành viên xác nhận';
    case 'PENDING_APPROVAL': return 'Chờ quản lý duyệt';
    case 'APPROVED': return 'Đã duyệt, chờ áp dụng';
    case 'APPLIED': return 'Đã áp dụng';
    case 'REJECTED': return 'Bị từ chối';
    case 'CANCELLED': return 'Đã hủy';
    default: return status ?? '—';
  }
}

/**
 * Lý do không gán/thao tác được: Backend danh bạ trả câu tiếng Việt sẵn,
 * candidate role có thể trả mã; mã được dịch, câu sẵn giữ nguyên.
 */
export function disabledReasonLabel(reason?: string | null): string | null {
  if (!reason) return null;
  if (reason.includes(' ')) return reason;
  if (reason.startsWith('CAPABILITY_NOT_SELECTED:')) {
    const capability = capabilityLabel(reason.slice('CAPABILITY_NOT_SELECTED:'.length));
    return `Chưa chọn tính năng ${capability ?? ''} cho tổ chức nên chưa gán được vai trò này.`;
  }
  switch (reason) {
    case 'ROLE_PROTECTED':
    case 'PROTECTED_ROLE':
    case 'PERMISSION_PROTECTED_OWNER_ONLY':
      return 'Vai trò được bảo vệ: chỉ chủ sở hữu của tổ chức đích mới gán được.';
    case 'ROLE_INACTIVE': return 'Vai trò đang ngừng hoạt động.';
    case 'ROLE_NOT_CLASSIFIED':
    case 'PERMISSION_NOT_CLASSIFIED':
      return 'Vai trò chưa được phân loại cấp quyền nên chưa gán được.';
    case 'GRANT_CEILING_EXCEEDED':
    case 'GRANT_NOT_DELEGABLE':
      return 'Vai trò vượt trần quyền bạn được ủy quyền gán.';
    case 'ROLE_STEWARDSHIP_DENIED':
      return 'Vai trò thuộc cấp tổ chức khác quản lý, không gán tại đây.';
    case 'CAPABILITY_REQUIRED':
      return 'Tổ chức đích chưa chọn tính năng cần cho vai trò này.';
    default:
      return 'Không gán được vai trò này tại tổ chức đích.';
  }
}

/** Mã lỗi nghiệp vụ từ envelope Backend (code/status/message). */
export function errorCode(error: unknown): string {
  const e = error as { error?: { code?: string; status?: string }; status?: number } | null;
  return e?.error?.code ?? e?.error?.status ?? '';
}

export function errorStatus(error: unknown): number {
  return (error as { status?: number } | null)?.status ?? 0;
}

/**
 * API danh bạ kỳ + facade mời theo WorkingContext.
 * Request đích danh gắn WORKSPACE_CONTEXT_TARGET để interceptor gửi
 * X-Context-Type/Id của đúng tab; đích Merchant/Store con của GROUP còn
 * gắn X-Merchant-Id selector khớp đích (facade đối chiếu, lệch trả 409
 * INVITATION_CONTEXT_SELECTION_REQUIRED).
 */
@Injectable({ providedIn: 'root' })
export class WorkingDirectoryApi {
  private readonly api = inject(ApiService);

  private context(workspace: WorkspaceRef): { context: HttpContext } {
    return { context: new HttpContext().set(WORKSPACE_CONTEXT_TARGET, { type: workspace.type, id: workspace.id }) };
  }

  private merchantSelector(merchantId?: string | null): HttpHeaders | undefined {
    return merchantId ? new HttpHeaders().set('X-Merchant-Id', merchantId) : undefined;
  }

  directory(workspace: WorkspaceRef, query: DirectoryQuery): Observable<PageResult<WorkingDirectoryEntry>> {
    return this.api.get<BackendPage<WorkingDirectoryEntry>>(
      '/api/v1/memberships/working/context-directory',
      {
        level: query.level || undefined,
        childSpaceId: query.childSpaceId || undefined,
        keyword: query.keyword || undefined,
        status: query.status || undefined,
        page: query.page,
        size: query.size,
      },
      undefined,
      this.context(workspace),
    ).pipe(map((page) => ({ rows: page.content ?? [], total: page.totalElements ?? 0 })));
  }

  detail(workspace: WorkspaceRef, workingId: string): Observable<WorkingDetail> {
    return this.api.get<WorkingDetail>(
      `/api/v1/memberships/working/${encodeURIComponent(workingId)}/context-detail`,
      undefined, undefined, this.context(workspace),
    );
  }

  roleCandidates(workspace: WorkspaceRef, workingId: string): Observable<RoleCandidateView[]> {
    return this.api.get<RoleCandidateView[]>(
      `/api/v1/memberships/working/${encodeURIComponent(workingId)}/role-candidates`,
      undefined, undefined, this.context(workspace),
    );
  }

  changeRole(workingId: string, roleId: string, reason: string, expectedVersion: number): Observable<unknown> {
    return this.api.put(`/api/v1/memberships/working/${encodeURIComponent(workingId)}/role`,
      { roleId, reason, expectedVersion });
  }

  updateTerm(workingId: string, body: {
    start: string; end: string | null; timeZoneId: string; reason: string; expectedVersion: number;
  }): Observable<unknown> {
    return this.api.put(`/api/v1/memberships/working/${encodeURIComponent(workingId)}/term`, body);
  }

  suspendMember(workingId: string, reason: string, expectedVersion: number): Observable<unknown> {
    return this.api.post(`/api/v1/memberships/working/${encodeURIComponent(workingId)}/member/suspend`,
      { reason, expectedVersion });
  }

  activateMember(workingId: string, reason: string, expectedVersion: number): Observable<unknown> {
    return this.api.post(`/api/v1/memberships/working/${encodeURIComponent(workingId)}/member/activate`,
      { reason, expectedVersion });
  }

  terminate(workingId: string, reason: string, expectedVersion: number): Observable<unknown> {
    return this.api.post(`/api/v1/memberships/working/${encodeURIComponent(workingId)}/terminate`,
      { reason, expectedVersion });
  }

  /** Tổ chức con trong nhánh context (workspace-targets hiện có). */
  targets(workspace: WorkspaceRef, type: 'MERCHANT' | 'STORE', page: number, size: number)
    : Observable<PageResult<WorkspaceTarget>> {
    return this.api.get<{ items: WorkspaceTarget[]; totalElements: number }>(
      '/api/v1/authorization/views/workspace-targets',
      { type, keyword: '', page, size },
      undefined,
      this.context(workspace),
    ).pipe(map((result) => ({ rows: result.items ?? [], total: result.totalElements ?? 0 })));
  }

  inviteCandidates(workspace: WorkspaceRef, targetScope: WorkingScope, targetId: string,
    merchantSelector?: string | null): Observable<InvitationCandidates> {
    return this.api.get<InvitationCandidates>(
      '/api/v1/membership-invitations/role-candidates',
      { targetScope, targetId },
      this.merchantSelector(merchantSelector),
      this.context(workspace),
    );
  }

  createInvitation(command: CreateInvitationCommand, merchantSelector?: string | null)
    : Observable<InvitationResult> {
    return this.api.post<InvitationResult>('/api/v1/membership-invitations', command,
      this.merchantSelector(merchantSelector));
  }
}
