import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { environment } from '../../core/environment';

export interface MemberDirectoryItem {
  readonly memberId: string;
  readonly displayName: string;
  readonly email: string;
  readonly level: string;
  readonly groupName: string | null;
  readonly merchantName: string | null;
  readonly storeName: string | null;
  readonly roleNames: readonly string[];
  /** Trạng thái làm việc tại tổ chức (WorkingStatus), không phải trạng thái tài khoản. */
  readonly status: string;
  /**
   * Trạng thái tài khoản: danh bạ hiện chưa trả các trường này (chỉ GET
   * chi tiết có), khai báo optional để badge tự hiện khi Backend bổ sung.
   */
  readonly accountStatus?: string | null;
  readonly statusOrigin?: string | null;
  readonly suspendedUntil?: string | null;
}

export interface MemberDirectoryPage {
  readonly rows: readonly MemberDirectoryItem[];
  readonly total: number;
}

export interface MemberNameSync {
  readonly status: 'NONE' | 'PENDING' | 'SYNCED' | 'FAILED';
  readonly nameChangeSeq: number | null;
  readonly attemptCount: number;
  readonly lastError: string | null;
  readonly updatedAt: string | null;
  readonly newFirstName: string | null;
  readonly newLastName: string | null;
}

export interface MemberDetail {
  readonly membershipId: string;
  readonly subject: string;
  readonly firstName: string;
  readonly lastName: string;
  readonly fullName: string;
  readonly email: string;
  readonly phone: string | null;
  /** Trạng thái tài khoản ACTIVE/INACTIVE/SUSPENDED. */
  readonly status: string;
  /** ADMIN_LOCK = khóa bởi admin; LIFECYCLE = INACTIVE vòng đời thường. */
  readonly statusOrigin: string | null;
  readonly suspendedUntil: string | null;
  readonly statusReason: string | null;
  readonly version: number;
  readonly nameSyncedAt: string | null;
  readonly nameSync: MemberNameSync;
}

export interface UpdateBasicInfoResult {
  readonly membershipId: string;
  readonly version: number;
  readonly phoneStatus: 'UPDATED' | 'UNCHANGED';
  readonly nameSyncStatus: 'PENDING' | 'UNCHANGED';
  readonly nameChangeSeq: number | null;
}

export interface AccountStatusResult {
  readonly membershipId: string;
  /** UPDATED khi chuyển đổi thật, UNCHANGED khi no-op trùng trạng thái. */
  readonly outcome: 'UPDATED' | 'UNCHANGED';
  readonly status: string;
  readonly statusOrigin: string | null;
  readonly suspendedUntil: string | null;
  readonly version: number;
}

export interface PasswordResetResult {
  /** RESET_EMAIL_SENT khi Backend đã gửi mail đặt lại mật khẩu. */
  readonly status: string;
  readonly maskedEmail: string;
  readonly requestedAt: string;
}

export interface RetryNameSyncResult {
  readonly membershipId: string;
  readonly nameSyncStatus: 'PENDING';
  readonly nameChangeSeq: number;
  readonly attemptCount: number;
}

/** Logic gọi API thư mục member phẳng, tách riêng khỏi view. */
@Injectable({ providedIn: 'root' })
export class MemberDirectoryApi {
  private readonly http = inject(HttpClient);

  list(level: string, keyword: string, status: string, sort: string,
      direction: string, page: number, size: number): Observable<MemberDirectoryPage> {
    let params = new HttpParams()
      .set('level', level).set('sort', sort).set('direction', direction)
      .set('page', page).set('size', size);
    if (keyword.trim()) params = params.set('keyword', keyword.trim());
    if (status) params = params.set('status', status);
    return this.http
      .get<{ content?: readonly MemberDirectoryItem[]; totalElements?: number }>(
        environment.backendUrl + '/api/v1/system/members', { params })
      .pipe(map(result => ({ rows: result.content ?? [], total: result.totalElements ?? 0 })));
  }

  /** Chi tiết mới nhất cho modal sửa; memberId danh bạ chính là membershipId. */
  detail(membershipId: string): Observable<MemberDetail> {
    return this.http.get<MemberDetail>(
      environment.backendUrl + '/api/v1/system/members/' + encodeURIComponent(membershipId));
  }

  /** PUT luôn gửi đủ trường; phone null nghĩa xóa trắng về NULL. */
  updateBasicInfo(membershipId: string, body: {
    firstName: string; lastName: string; phone: string | null;
    expectedVersion: number; reason: string;
  }): Observable<UpdateBasicInfoResult> {
    return this.http.put<UpdateBasicInfoResult>(
      environment.backendUrl + '/api/v1/system/members/' + encodeURIComponent(membershipId) + '/basic-info',
      body);
  }

  /**
   * Khóa/mở khóa/đình chỉ/gỡ đình chỉ (commit 2/4 Backend). expectedVersion
   * lấy từ GET chi tiết nạp mới; đình chỉ kèm suspendedUntil ISO tương lai
   * tối đa 90 ngày. Quyền do Backend ép (SYSTEM_MEMBER_MANAGE cho khóa/mở,
   * SYSTEM_MEMBER_SUSPEND cho đình chỉ/gỡ), lỗi 403 hiện banner ở dialog.
   */
  changeAccountStatus(membershipId: string,
      action: 'LOCK' | 'UNLOCK' | 'SUSPEND' | 'UNSUSPEND',
      body: { reason: string; expectedVersion: number; suspendedUntil?: string })
      : Observable<AccountStatusResult> {
    const segment = {
      LOCK: 'lock', UNLOCK: 'unlock', SUSPEND: 'suspend', UNSUSPEND: 'unsuspend',
    }[action];
    return this.http.post<AccountStatusResult>(
      environment.backendUrl + '/api/v1/system/members/'
        + encodeURIComponent(membershipId) + '/' + segment,
      body);
  }

  /**
   * Đặt lại mật khẩu (commit 2/3 Backend): chỉ gửi lý do, không có mật
   * khẩu trong request; Backend gửi mail qua Keycloak execute-actions
   * và thu hồi mọi phiên của member. Quyền SYSTEM_MEMBER_PASSWORD_RESET
   * do Backend ép; 429 kèm header Retry-After và details.retryAt.
   */
  resetPassword(membershipId: string, reason: string)
      : Observable<PasswordResetResult> {
    return this.http.post<PasswordResetResult>(
      environment.backendUrl + '/api/v1/system/members/'
        + encodeURIComponent(membershipId) + '/password-reset',
      { reason });
  }

  retryNameSync(membershipId: string, expectedNameChangeSeq: number, reason: string)
      : Observable<RetryNameSyncResult> {
    return this.http.post<RetryNameSyncResult>(
      environment.backendUrl + '/api/v1/system/members/' + encodeURIComponent(membershipId) + '/name-sync/retry',
      { expectedNameChangeSeq, reason });
  }
}
