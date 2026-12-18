import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { environment } from '../../core/environment';

/** Cấp hiển thị: ADMIN = cấp hệ thống quản trị, CUSTOMER = cấp khách hàng nghiệp vụ. */
export type CatalogueLevel = 'ADMIN' | 'CUSTOMER';

/** Một permission trong catalogue. */
export interface PermissionItem {
  readonly code: string;
  readonly resource: string;
  readonly action: string;
  readonly permissionScope: string;
  readonly description: string;
  readonly status: string;
}

/** Một business role mẫu cấp hệ thống trong catalogue. */
export interface BusinessRoleItem {
  readonly roleId: string;
  readonly code: string;
  readonly name: string;
  readonly description: string;
  readonly roleScope: string;
  readonly status: string;
}

interface PageResponse<T> {
  readonly content?: readonly T[];
  readonly totalElements?: number;
}

/** Kết quả một trang danh sách kèm tổng số bản ghi. */
export interface CataloguePage<T> {
  readonly rows: readonly T[];
  readonly total: number;
}

/**
 * Logic gọi API catalogue Permission và Business Role cho System Portal,
 * tách riêng khỏi view. Chỉ đọc danh sách + tìm kiếm; thêm/sửa/xóa
 * chưa thực hiện ở giai đoạn này.
 */
@Injectable({ providedIn: 'root' })
export class SystemRolesApi {
  private readonly http = inject(HttpClient);

  /** Danh sách permission theo cấp ADMIN/CUSTOMER, tìm theo từ khóa. */
  listPermissions(level: CatalogueLevel, keyword: string, page: number, size: number): Observable<CataloguePage<PermissionItem>> {
    const params = this.params(level, keyword, page, size);
    return this.http
      .get<PageResponse<PermissionItem>>(environment.backendUrl + '/api/v1/permissions', { params })
      .pipe(map(page => this.toPage(page)));
  }

  /** Danh sách business role mẫu theo cấp ADMIN/CUSTOMER, tìm theo từ khóa. */
  listBusinessRoles(level: CatalogueLevel, keyword: string, page: number, size: number): Observable<CataloguePage<BusinessRoleItem>> {
    const params = this.params(level, keyword, page, size);
    return this.http
      .get<PageResponse<BusinessRoleItem>>(
        environment.backendUrl + '/api/v1/business-roles/system-catalogue', { params })
      .pipe(map(page => this.toPage(page)));
  }

  private params(level: CatalogueLevel, keyword: string, page: number, size: number): HttpParams {
    let params = new HttpParams().set('level', level).set('page', String(page)).set('size', String(size));
    if (keyword.trim()) params = params.set('keyword', keyword.trim());
    return params;
  }

  private toPage<T>(page: PageResponse<T>): CataloguePage<T> {
    if (!page || !Array.isArray(page.content)) {
      throw new Error('Backend trả danh sách không đúng hợp đồng.');
    }
    return { rows: page.content, total: page.totalElements ?? page.content.length };
  }
}
