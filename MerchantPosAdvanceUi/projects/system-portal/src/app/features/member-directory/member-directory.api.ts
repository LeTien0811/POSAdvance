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
}
