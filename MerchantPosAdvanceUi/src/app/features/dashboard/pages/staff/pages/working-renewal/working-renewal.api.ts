import { HttpContext } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { WORKSPACE_CONTEXT_TARGET } from '../../../../../../core/auth-http-context';
import { BackendPage } from '../../../../../../core/models/staff-access.model';
import { ApiService } from '../../../../../../core/services/systems/api.service';
import {
  PageResult, WorkingScope, WorkspaceRef, errorCode, errorStatus, renewalStatusLabel,
} from '../working-directory/working-directory.api';

export { renewalStatusLabel };

/** Trạng thái đơn gia hạn (enum Backend WorkingRenewalStatus). */
export type RenewalStatus =
  | 'DRAFT' | 'PENDING_SIGNATURE' | 'PENDING_APPROVAL' | 'APPROVED'
  | 'APPLIED' | 'REJECTED' | 'CANCELLED';

export const RENEWAL_STATUSES: readonly RenewalStatus[] = [
  'DRAFT', 'PENDING_SIGNATURE', 'PENDING_APPROVAL', 'APPROVED',
  'APPLIED', 'REJECTED', 'CANCELLED',
];

/**
 * Đơn gia hạn kỳ làm việc (RenewalResponse commit 3). Role giữ nguyên theo
 * kỳ cũ, múi giờ lấy từ kỳ cũ (DraftRequest không nhận timezone), kỳ mới
 * bắt buộc có ngày kết thúc và bắt đầu không sớm hơn ngày kết thúc kỳ cũ.
 * contentHash là mã kiểm chứng nội dung revision đã gửi ký, không phải
 * token; FE chỉ hiển thị rút gọn và gửi lại khi ký/duyệt đúng revision.
 */
export interface RenewalView {
  renewalId: string;
  workingId: string;
  memberId: string;
  workingScope: WorkingScope;
  workingSpaceId: string;
  roleId: string | null;
  workingStart: string;
  workingEnd: string;
  timeZoneId: string;
  description: string | null;
  status: RenewalStatus;
  revision: number;
  contentHash: string | null;
  signedAt: string | null;
  decidedAt: string | null;
  decidedBy: string | null;
  decisionReason: string | null;
  newWorkingId: string | null;
  previousRenewalId: string | null;
  version: number;
  cancelledBy: string | null;
  cancellationReason: string | null;
  cancelledAt: string | null;
  /** Người lập đơn; createdByMe do Backend tính theo actor (commit 6/6). */
  createdBy?: string | null;
  createdByMe?: boolean;
}

/** Lập/sửa đơn: roleId bỏ trống để Backend giữ nguyên role kỳ cũ. */
export interface RenewalDraftCommand {
  workingId: string;
  workingStart: string;
  workingEnd: string;
  description?: string;
  version?: number;
}

export interface RenewalActions {
  edit: boolean;
  submit: boolean;
  returnToDraft: boolean;
  approve: boolean;
  managerReject: boolean;
  cancel: boolean;
}

/**
 * Thao tác quản lý theo trạng thái + quyền thật STAFF_MANAGE/MEMBER_MANAGE.
 * Ràng buộc người lập (sửa/gửi/thu về nháp chỉ người lập, không tự duyệt
 * trừ DEC-03) do Backend enforce và trả lỗi hiển thị nguyên trạng.
 * Hủy được mọi đơn còn sống kể cả APPROVED chưa áp dụng (DEC-04).
 */
export function renewalActions(status: string, canManage: boolean): RenewalActions {
  const none: RenewalActions = {
    edit: false, submit: false, returnToDraft: false,
    approve: false, managerReject: false, cancel: false,
  };
  if (!canManage) return none;
  switch (status) {
    case 'DRAFT':
      return { ...none, edit: true, submit: true, cancel: true };
    case 'PENDING_SIGNATURE':
      return { ...none, edit: true, returnToDraft: true, cancel: true };
    case 'PENDING_APPROVAL':
      return { ...none, edit: true, approve: true, managerReject: true, cancel: true };
    case 'APPROVED':
      return { ...none, cancel: true };
    default:
      return none;
  }
}

/** Member chỉ ký/từ chối khi đơn chờ xác nhận của chính mình. */
export function memberCanRespond(status: string): boolean {
  return status === 'PENDING_SIGNATURE';
}

/** Mã kiểm chứng rút gọn thân thiện, không hiển thị toàn bộ hash. */
export function shortContentHash(hash?: string | null): string {
  if (!hash) return 'chưa gửi ký';
  return hash.length > 10 ? `${hash.slice(0, 10)}…` : hash;
}

/**
 * Thông báo lỗi gia hạn tiếng Việt. Ưu tiên mã nghiệp vụ Backend; lỗi
 * 404 tự phục vụ hiển thị chung một câu (anti-enumeration), không lộ đơn
 * của người khác có tồn tại hay không.
 */
export function renewalErrorMessage(error: unknown, fallback: string): string {
  switch (errorCode(error)) {
    case 'RENEWAL_SELF_APPROVAL_DENIED':
      return 'Người lập đơn không tự duyệt được; cần quản lý khác trong nhánh duyệt (trừ ngoại lệ quản lý cao nhất).';
    case 'RENEWAL_LIVE_EXISTS':
      return 'Kỳ làm việc đã có đơn gia hạn đang xử lý. Hãy mở đơn hiện hữu thay vì lập đơn mới.';
    case 'RENEWAL_ROLE_CHANGE_SEPARATE':
      return 'Gia hạn giữ nguyên vai trò hiện tại; đổi vai trò là thao tác riêng trong danh bạ.';
    case 'RENEWAL_UNLIMITED_TERM':
      return 'Kỳ làm việc không thời hạn nên không cần gia hạn.';
    case 'RENEWAL_TERMINATED_TERM':
      return 'Kỳ làm việc đã bị chấm dứt chủ động nên không gia hạn được.';
    case 'RENEWAL_TERM_NOT_STARTED':
      return 'Kỳ làm việc chưa bắt đầu nên chưa lập được đơn gia hạn.';
    case 'RENEWAL_NEWER_TERM_EXISTS':
      return 'Thành viên đã có kỳ làm việc mới nên không gia hạn kỳ cũ.';
    case 'RENEWAL_MEMBER_INACTIVE':
      return 'Tài khoản thành viên đang bị khóa hoặc đình chỉ nên chưa gia hạn được.';
    case 'WORKING_OWNER_PROTECTED':
      return 'Không gia hạn kỳ của chủ sở hữu hoặc quản trị hệ thống.';
    case 'RENEWAL_TERM_INVALID':
      return 'Kỳ mới chưa hợp lệ: ngày bắt đầu không sớm hơn ngày kết thúc kỳ cũ và ngày kết thúc phải sau ngày bắt đầu.';
    case 'RENEWAL_NOT_FOUND':
      return 'Không tìm thấy đơn gia hạn.';
    default:
      break;
  }
  const status = errorStatus(error);
  if (status === 404) return 'Không tìm thấy đơn gia hạn.';
  if (status === 409) {
    return 'Đơn gia hạn đã thay đổi ở nơi khác (trạng thái hoặc phiên bản nội dung). Nội dung bạn nhập vẫn được giữ; hãy kiểm tra bản mới nhất rồi thử lại.';
  }
  if (status === 403) {
    return 'Bạn không có quyền thực hiện thao tác này tại phạm vi hiện tại, hoặc thao tác thuộc về người lập/quản lý khác trong nhánh.';
  }
  if (status === 429) return 'Bạn thao tác quá nhanh, hãy thử lại sau ít phút.';
  return fallback;
}

const BASE = '/api/v1/memberships/working/renewals';

/**
 * API gia hạn theo WorkingContext (commit 5). Request quản lý gắn
 * WORKSPACE_CONTEXT_TARGET snapshot lúc gửi để interceptor gửi
 * X-Context-Type/Id của đúng tab; Backend đối chiếu nhánh kỳ đích.
 * Endpoint tự phục vụ /me, sign, reject không yêu cầu quyền danh bạ.
 */
@Injectable({ providedIn: 'root' })
export class WorkingRenewalApi {
  private readonly api = inject(ApiService);

  private context(workspace: WorkspaceRef): { context: HttpContext } {
    return { context: new HttpContext().set(WORKSPACE_CONTEXT_TARGET, { type: workspace.type, id: workspace.id }) };
  }

  /** Danh sách đơn quản lý được trong context, lọc trạng thái trước phân trang. */
  managed(workspace: WorkspaceRef, status: string, page: number, size: number)
    : Observable<PageResult<RenewalView>> {
    return this.api.get<BackendPage<RenewalView>>(
      `${BASE}/managed`,
      { status: status || undefined, page, size },
      undefined,
      this.context(workspace),
    ).pipe(map((result) => ({ rows: result.content ?? [], total: result.totalElements ?? 0 })));
  }

  detail(workspace: WorkspaceRef, renewalId: string): Observable<RenewalView> {
    return this.api.get<RenewalView>(
      `${BASE}/${encodeURIComponent(renewalId)}`, undefined, undefined, this.context(workspace));
  }

  create(workspace: WorkspaceRef, command: RenewalDraftCommand): Observable<RenewalView> {
    return this.api.post<RenewalView>(BASE, command, undefined, this.context(workspace));
  }

  /** Sửa đơn (người lập): revision tăng, chữ ký cũ mất hiệu lực, về nháp. */
  edit(workspace: WorkspaceRef, renewalId: string, command: RenewalDraftCommand)
    : Observable<RenewalView> {
    return this.api.patch<RenewalView>(
      `${BASE}/${encodeURIComponent(renewalId)}`, command, undefined, this.context(workspace));
  }

  /** Gửi member ký xác nhận (chỉ người lập, từ nháp). */
  submit(workspace: WorkspaceRef, renewalId: string, version: number): Observable<RenewalView> {
    return this.api.post<RenewalView>(
      `${BASE}/${encodeURIComponent(renewalId)}/submit`, { version }, undefined, this.context(workspace));
  }

  /** Thu đơn chưa ký về nháp kèm lý do (chỉ người lập). */
  returnToDraft(workspace: WorkspaceRef, renewalId: string, version: number, reason: string)
    : Observable<RenewalView> {
    return this.api.post<RenewalView>(
      `${BASE}/${encodeURIComponent(renewalId)}/return-to-draft`,
      { version, reason }, undefined, this.context(workspace));
  }

  /** Quản lý duyệt trực tiếp sau khi member đã ký đúng revision. */
  approve(workspace: WorkspaceRef, renewalId: string, version: number,
    contentHash: string | null, reason?: string): Observable<RenewalView> {
    return this.api.post<RenewalView>(
      `${BASE}/${encodeURIComponent(renewalId)}/approve`,
      { version, contentHash, reason: reason || undefined }, undefined, this.context(workspace));
  }

  /** Quản lý từ chối sau khi member đã ký, kèm lý do bắt buộc. */
  managerReject(workspace: WorkspaceRef, renewalId: string, version: number,
    contentHash: string | null, reason: string): Observable<RenewalView> {
    return this.api.post<RenewalView>(
      `${BASE}/${encodeURIComponent(renewalId)}/manager-reject`,
      { version, contentHash, reason }, undefined, this.context(workspace));
  }

  /** Hủy đơn còn sống kèm lý do, kể cả APPROVED chưa áp dụng (DEC-04). */
  cancel(workspace: WorkspaceRef, renewalId: string, version: number, reason: string)
    : Observable<RenewalView> {
    return this.api.post<RenewalView>(
      `${BASE}/${encodeURIComponent(renewalId)}/cancel`,
      { version, reason }, undefined, this.context(workspace));
  }

  /** Đơn của chính member; không yêu cầu MEMBERSHIP_DIRECTORY. */
  own(page: number, size: number): Observable<PageResult<RenewalView>> {
    return this.api.get<BackendPage<RenewalView>>(`${BASE}/me`, { page, size })
      .pipe(map((result) => ({ rows: result.content ?? [], total: result.totalElements ?? 0 })));
  }

  /** Chi tiết đơn của chính member; đơn người khác trả 404 chung. */
  ownDetail(renewalId: string): Observable<RenewalView> {
    return this.api.get<RenewalView>(`${BASE}/me/${encodeURIComponent(renewalId)}`);
  }

  /** Member ký xác nhận đúng revision (confirmed + contentHash + version). */
  sign(renewalId: string, version: number, contentHash: string | null): Observable<RenewalView> {
    return this.api.post<RenewalView>(
      `${BASE}/${encodeURIComponent(renewalId)}/sign`, { version, contentHash, confirmed: true });
  }

  /** Member từ chối đơn của mình kèm lý do bắt buộc. */
  reject(renewalId: string, version: number, reason: string): Observable<RenewalView> {
    return this.api.post<RenewalView>(
      `${BASE}/${encodeURIComponent(renewalId)}/reject`, { version, reason });
  }
}
