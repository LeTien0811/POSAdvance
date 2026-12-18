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
  readonly status: string;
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
  readonly status: string;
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

  retryNameSync(membershipId: string, expectedNameChangeSeq: number, reason: string)
      : Observable<RetryNameSyncResult> {
    return this.http.post<RetryNameSyncResult>(
      environment.backendUrl + '/api/v1/system/members/' + encodeURIComponent(membershipId) + '/name-sync/retry',
      { expectedNameChangeSeq, reason });
  }
}
