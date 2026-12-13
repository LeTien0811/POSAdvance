import { inject, Injectable, signal } from '@angular/core';
import { Observable } from 'rxjs';
import { finalize, map, tap } from 'rxjs/operators';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';

export type SharingResourceType = 'CATEGORY' | 'PRODUCT' | 'PRICEBOOK';
export type SharingTargetScope = 'ALL' | 'MERCHANT' | 'STORE';
export type SharingGrantStatus = 'ACTIVE' | 'REVOKED' | 'EXPIRED';

export interface CreateSharingGrantRequest {
  resourceType: SharingResourceType;
  resourceId: string;
  targetScope: SharingTargetScope;
  targetId: string;
  allowedActions: string; // ví dụ: "DISCOVER,VIEW,ADOPT"
  validUntil?: string;
}

export interface SharingGrantResponse {
  grantId: string;
  resourceType: SharingResourceType;
  resourceId: string;
  ownerScope: string;
  ownerId: string;
  targetScope: SharingTargetScope;
  targetId: string;
  allowedActions: string;
  status: SharingGrantStatus;
  validFrom: string;
  validUntil?: string;
}

@Injectable({
  providedIn: 'root',
})
export class ResourceSharingService {
  private readonly apiService = inject(ApiService);
  private readonly logger = inject(NGXLogger);

  private readonly grantsUrl = '/api/v1/authorization/sharing-grants';

  private readonly _grants = signal<SharingGrantResponse[]>([]);
  private readonly _isLoading = signal<boolean>(false);

  public readonly grants = this._grants.asReadonly();
  public readonly isLoading = this._isLoading.asReadonly();

  /**
   * Tạo chia sẻ tài nguyên mới (POST /api/v1/authorization/sharing-grants)
   * Yêu cầu quyền: RESOURCE_SHARE_PUBLISH
   */
  public createGrant(request: CreateSharingGrantRequest): Observable<SharingGrantResponse> {
    this._isLoading.set(true);
    return this.apiService.post<any>(this.grantsUrl, request).pipe(
      map((res) => (res && res.data ? res.data : res) as SharingGrantResponse),
      tap((newGrant) => {
        this._grants.update((list) => [newGrant, ...list]);
        this.logger.info('Tạo chia sẻ tài nguyên thành công', { grantId: newGrant.grantId });
      }),
      finalize(() => this._isLoading.set(false)),
    );
  }

  /**
   * Lấy danh sách chia sẻ của tôi (GET /api/v1/authorization/sharing-grants)
   * Yêu cầu quyền: RESOURCE_SHARE_DISCOVER
   */
  public listGrants(): Observable<SharingGrantResponse[]> {
    this._isLoading.set(true);
    return this.apiService.get<any>(this.grantsUrl).pipe(
      map((res) => {
        const list = Array.isArray(res) ? res : (res && res.data ? res.data : []);
        return list as SharingGrantResponse[];
      }),
      tap((list) => this._grants.set(list)),
      finalize(() => this._isLoading.set(false)),
    );
  }

  /**
   * Thu hồi quyền chia sẻ (POST /api/v1/authorization/sharing-grants/{grantId}/revoke)
   * Yêu cầu quyền: RESOURCE_SHARE_REVOKE
   */
  public revokeGrant(grantId: string): Observable<SharingGrantResponse> {
    this._isLoading.set(true);
    const url = `${this.grantsUrl}/${encodeURIComponent(grantId)}/revoke`;
    return this.apiService.post<any>(url, {}).pipe(
      map((res) => (res && res.data ? res.data : res) as SharingGrantResponse),
      tap((updated) => {
        this._grants.update((list) =>
          list.map((g) => (g.grantId === grantId ? { ...g, status: 'REVOKED' } : g)),
        );
        this.logger.info('Thu hồi chia sẻ tài nguyên thành công', { grantId });
      }),
      finalize(() => this._isLoading.set(false)),
    );
  }
}
