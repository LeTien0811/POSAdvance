import { Injectable, inject } from '@angular/core';
import { Observable, defer, map, of, switchMap, throwError } from 'rxjs';
import { ApiService } from '../../../../../../core/services/systems/api.service';
import {
  BackendPage,
  BusinessRoleDefinition,
  RoleAudit,
  SystemPermission,
  capabilityLabel,
} from '../../../../../../core/models/staff-access.model';

/** Tab nguồn role: role của tổ chức hoặc role mẫu hệ thống (chỉ đọc/sao chép). */
export type RoleSourceTab = 'ORGANIZATION' | 'SYSTEM_TEMPLATE';

/** Phạm vi role Customer tạo được theo WorkingContext. */
export type CustomerRoleScope = 'GROUP' | 'MERCHANT' | 'STORE';

/** Bộ lọc danh sách role gửi lên Backend (lọc trước phân trang phía server). */
export interface RoleListQuery {
  readonly source: RoleSourceTab | 'ALL';
  readonly keyword: string;
  readonly roleScope: CustomerRoleScope | '';
  readonly status: 'ACTIVE' | 'INACTIVE' | '';
  readonly page: number;
  readonly size: number;
}

/** Một trang kết quả kèm tổng số bản ghi phía Backend. */
export interface RolePage<T> {
  readonly rows: readonly T[];
  readonly total: number;
}

/** Payload tạo role mới; mã do người dùng nhập, Backend kiểm tra trùng toàn cục. */
export interface CreateRoleCommand {
  readonly code: string;
  readonly name: string;
  readonly description: string;
  readonly roleScope: CustomerRoleScope;
  readonly permissionCodes: readonly { permissionId: string }[];
}

/**
 * Payload PUT một đường duy nhất của Backend: sửa metadata tại chỗ khi tập
 * permission không đổi; đổi tập permission hoặc role mẫu thì Backend tạo
 * bản sao CUSTOM_<UUID> (copiedToNewRole) và không tự chuyển member.
 */
export interface UpdateRoleCommand {
  readonly version: number;
  readonly name: string;
  readonly description: string;
  readonly permissionCodes: readonly { permissionId: string }[];
}

/** Lỗi nạp đa trang không trọn: khóa lưu, người dùng thử nạp lại. */
export const INCOMPLETE_PAGE_LOAD = 'INCOMPLETE_PAGE_LOAD';

/**
 * Nạp trọn mọi trang của một danh sách phân trang phía server.
 * Điều kiện dừng: còn dòng mới và chưa đủ tổng thì nạp trang kế; trang rỗng
 * hoặc trang chỉ chứa dòng trùng (không tiến triển) khi chưa đủ tổng là
 * nạp thiếu (ném lỗi) thay vì đệ quy tới giới hạn trang và tràn stack
 * hoặc âm thầm thiếu dữ liệu. Khử trùng theo khóa để trang chồng lấn không
 * nhân đôi lựa chọn. Hủy đăng ký (đổi workspace) hủy cả chuỗi nạp.
 */
export function collectAllPages<T>(
  fetchPage: (page: number) => Observable<RolePage<T>>,
  keyOf: (item: T) => string,
): Observable<T[]> {
  const step = (page: number, collected: Map<string, T>): Observable<T[]> =>
    fetchPage(page).pipe(
      switchMap((result) => {
        const before = collected.size;
        for (const row of result.rows) {
          const key = keyOf(row);
          if (!collected.has(key)) collected.set(key, row);
        }
        if (collected.size === before && collected.size < result.total) {
          return throwError(() => new Error(INCOMPLETE_PAGE_LOAD));
        }
        if (result.rows.length > 0 && collected.size < result.total) {
          if (page >= 1000) return throwError(() => new Error(INCOMPLETE_PAGE_LOAD));
          return step(page + 1, collected);
        }
        if (collected.size < result.total) {
          return throwError(() => new Error(INCOMPLETE_PAGE_LOAD));
        }
        return of([...collected.values()]);
      }),
    );
  return defer(() => step(0, new Map<string, T>()));
}

/** Nhãn tiếng Việt cho mã lý do role không sửa/đổi trạng thái được (Backend tính). */
export function roleDisabledReasonLabel(code?: string | null): string | null {
  switch (code) {
    case 'ROLE_PROTECTED':
      return 'Role khởi tạo được hệ thống bảo vệ, không sửa tại đây.';
    case 'OWN_ROLE':
      return 'Đây là role đang gắn cho chính bạn, không tự sửa.';
    case 'SYSTEM_TEMPLATE_COPY_ONLY':
      return 'Role mẫu hệ thống chỉ xem và sao chép để tùy chỉnh.';
    case 'ROLE_MANAGE_PERMISSION_REQUIRED':
      return 'Bạn chưa có quyền quản lý vai trò trong không gian này.';
    case 'ROLE_STEWARDSHIP_DENIED':
      return 'Role dùng chung của cấp trên: chỉ xem và sao chép tại đây, muốn sửa hãy chuyển lên cấp sở hữu.';
    default:
      return code ? 'Không thao tác được với role này tại không gian hiện tại.' : null;
  }
}

/** Nhãn tiếng Việt cho mã lý do một permission không cấp được (Backend tính). */
export function permissionDisabledReasonLabel(code?: string | null): string | null {
  if (!code) return null;
  if (code.startsWith('CAPABILITY_NOT_SELECTED:')) {
    const capability = capabilityLabel(code.slice('CAPABILITY_NOT_SELECTED:'.length));
    return `Chưa chọn tính năng ${capability ?? ''} cho tổ chức nên chưa cấp được quyền này.`;
  }
  switch (code) {
    case 'PERMISSION_INACTIVE':
      return 'Quyền đang ngừng hoạt động.';
    case 'PERMISSION_PROTECTED_OWNER_ONLY':
      return 'Quyền được bảo vệ: chỉ chủ sở hữu của tổ chức mới cấp được.';
    case 'PERMISSION_NOT_CLASSIFIED':
      return 'Quyền chưa được phân loại cấp quyền nên chưa cấp được.';
    case 'PERMISSION_SYSTEM_ONLY':
      return 'Quyền chỉ dành cho hệ thống, không cấp cho vai trò tổ chức.';
    case 'PERMISSION_SERVICE_ONLY':
      return 'Quyền chỉ dành cho dịch vụ nội bộ, không cấp cho vai trò tổ chức.';
    default:
      return 'Quyền này chưa cấp được trong không gian hiện tại.';
  }
}

/**
 * Logic gọi API role Customer cho Merchant Portal, tách khỏi view.
 * WorkingContext của tab được interceptor gắn theo header; Backend là nơi
 * quyết định quyền, stewardship, trần cấp quyền và capability.
 */
@Injectable({ providedIn: 'root' })
export class RoleManagementApi {
  private readonly api = inject(ApiService);

  /** Danh sách role theo tab nguồn + bộ lọc, phân trang phía server. */
  listRoles(query: RoleListQuery): Observable<RolePage<BusinessRoleDefinition>> {
    return this.api
      .get<BackendPage<BusinessRoleDefinition>>('/api/v1/business-roles', {
        source: query.source,
        keyword: query.keyword.trim() || undefined,
        roleScope: query.roleScope || undefined,
        status: query.status || undefined,
        page: query.page,
        size: query.size,
      })
      .pipe(map((page) => this.toPage(page)));
  }

  /** Một trang permission có thể chọn cho roleScope đích, kèm cờ grantable. */
  permissionPage(
    roleScope: CustomerRoleScope,
    page: number,
    size = 100,
  ): Observable<RolePage<SystemPermission>> {
    return this.api
      .get<BackendPage<SystemPermission>>('/api/v1/permissions', { roleScope, page, size })
      .pipe(map((result) => this.toPage(result)));
  }

  /** Nạp trọn mọi trang permission; nạp thiếu thì lỗi để khóa nút lưu. */
  allPermissionOptions(roleScope: CustomerRoleScope): Observable<SystemPermission[]> {
    return collectAllPages(
      (page) => this.permissionPage(roleScope, page),
      (permission) => permission.permissionId,
    );
  }

  /**
   * Ứng viên role thay thế khi ngừng dùng: ACTIVE, cùng phạm vi, nhìn thấy
   * được trong WorkingContext và gán được theo trần của actor (Backend vẫn
   * kiểm tra lại grant ceiling + capability khi xác nhận).
   */
  replacementCandidates(
    roleScope: CustomerRoleScope,
    excludeRoleId: string,
  ): Observable<BusinessRoleDefinition[]> {
    return collectAllPages(
      (page) =>
        this.listRoles({
          source: 'ALL',
          keyword: '',
          roleScope,
          status: 'ACTIVE',
          page,
          size: 100,
        }),
      (role) => role.roleId,
    ).pipe(
      map((roles) =>
        roles.filter((role) => role.roleId !== excludeRoleId && role.assignable),
      ),
    );
  }

  create(command: CreateRoleCommand): Observable<BusinessRoleDefinition> {
    return this.api.post<BusinessRoleDefinition>('/api/v1/business-roles', command);
  }

  /** Sửa metadata tại chỗ hoặc tạo bản sao khi đổi tập permission/role mẫu. */
  update(roleId: string, command: UpdateRoleCommand): Observable<BusinessRoleDefinition> {
    return this.api.put<BusinessRoleDefinition>(
      `/api/v1/business-roles/${encodeURIComponent(roleId)}`,
      command,
    );
  }

  /**
   * Ngừng dùng/kích hoạt lại. Role thay thế rỗng (sau trim) thì không gửi
   * tham số, tránh Backend hiểu là mã role thay thế không hợp lệ.
   */
  changeStatus(
    roleId: string,
    version: number,
    status: 'ACTIVE' | 'INACTIVE',
    replacementRoleId?: string,
  ): Observable<BusinessRoleDefinition> {
    const params = new URLSearchParams({ version: String(version), status });
    const replacement = replacementRoleId?.trim() || undefined;
    if (replacement) params.set('replacementRoleId', replacement);
    return this.api.patch<BusinessRoleDefinition>(
      `/api/v1/business-roles/${encodeURIComponent(roleId)}/status?${params.toString()}`,
      {},
    );
  }

  /** Lịch sử thay đổi role; Backend đòi quyền ROLE_AUDIT_READ riêng. */
  history(roleId: string, page: number, size: number): Observable<RolePage<RoleAudit>> {
    return this.api
      .get<BackendPage<RoleAudit>>(
        `/api/v1/business-roles/${encodeURIComponent(roleId)}/history`,
        { page, size },
      )
      .pipe(map((result) => this.toPage(result)));
  }

  private toPage<T>(page: BackendPage<T>): RolePage<T> {
    if (!page || !Array.isArray(page.content)) {
      throw new Error('Backend trả danh sách không đúng hợp đồng.');
    }
    return { rows: page.content, total: page.totalElements ?? page.content.length };
  }
}
