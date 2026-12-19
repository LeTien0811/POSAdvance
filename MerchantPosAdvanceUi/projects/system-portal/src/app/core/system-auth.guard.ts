import { HttpClient } from '@angular/common/http';
import { inject } from '@angular/core';
import { CanActivateFn, Router, UrlTree } from '@angular/router';
import { catchError, map, Observable, of } from 'rxjs';
import { environment } from './environment';
import { SystemSessionService } from './system-session.service';

/**
 * Bằng chứng actor do Backend trả từ GET /api/v1/authorization/views
 * (WorkspaceViewController). Chỉ dùng membershipScope/membershipType
 * do Backend xác minh từ WorkingContext; không suy quyền từ JWT role.
 * Backend công bố catalogue View/Action hệ thống + AI (AUTH-11) ánh xạ
 * từ permission đã cấp thật; guard lưu catalogue cho navigation.
 */
interface WorkspaceViewsEvidence {
  readonly membershipType?: unknown;
  readonly membershipScope?: unknown;
}

/** Loại System membership đã có trong Backend (MerchantRolesType, SystemMembershipService). */
const SYSTEM_MEMBERSHIP_TYPES: ReadonlySet<string> = new Set([
  'SYSTEM_ADMIN',
  'SYSTEM_MANAGER',
  'SYSTEM_OPERATOR',
  'SYSTEM_AUDITOR',
  'SYSTEM_STAFF',
]);

/** Scope nghiệp vụ đã biết: actor thuộc các scope này không vào System Portal. */
const BUSINESS_MEMBERSHIP_SCOPES: ReadonlySet<string> = new Set([
  'GROUP',
  'MERCHANT',
  'STORE',
  'BUSINESS',
]);

/** Chuẩn hóa một trường bằng chứng thành chuỗi viết hoa, rỗng nếu không hợp lệ. */
function evidenceText(value: unknown): string {
  return typeof value === 'string' ? value.trim().toUpperCase() : '';
}

/**
 * Quyết định guard từ bằng chứng Backend, fail-closed:
 * - Scope SYSTEM hoặc loại System membership: cho vào layout quản trị.
 * - Scope nghiệp vụ (Group/Merchant/Store/Business): ACCESS_DENIED,
 *   Merchant Member thuần không thấy navigation quản trị (H-01).
 * - Thiếu bằng chứng nhận diện được: BLOCKED_AUTHORIZATION_CATALOGUE,
 *   không cho qua mặc định khi Backend chưa công bố catalogue hệ thống.
 */
function decideAccess(
  evidence: WorkspaceViewsEvidence | null,
  router: Router,
): boolean | UrlTree {
  const scope = evidenceText(evidence?.membershipScope);
  const type = evidenceText(evidence?.membershipType);
  if (scope === 'SYSTEM' || SYSTEM_MEMBERSHIP_TYPES.has(type)) {
    return true;
  }
  if (BUSINESS_MEMBERSHIP_SCOPES.has(scope)) {
    return router.createUrlTree(['/forbidden']);
  }
  return router.createUrlTree(['/blocked-authorization']);
}

interface GuardHttpError {
  readonly status?: number;
  readonly error?: unknown;
}

/** Đọc thân lỗi Backend dạng object; thân không phải object thì coi như rỗng. */
function errorBody(error: GuardHttpError): Record<string, unknown> {
  return typeof error?.error === 'object' && error.error !== null
    ? (error.error as Record<string, unknown>)
    : {};
}

/** Ánh xạ lỗi HTTP sang trạng thái chặn rõ ràng, tách biệt hoàn toàn 401 và 403. */
function decideError(error: GuardHttpError, router: Router): UrlTree {
  if (error?.status === 401) {
    return router.createUrlTree(['/login-required']);
  }
  if (error?.status === 403) {
    // Mã nghiệp vụ nằm ở trường status của ErrorResponse Backend.
    const body = errorBody(error);
    const code = evidenceText(body['status'] ?? body['code']);
    if (code === 'ACCOUNT_LOCKED') {
      return router.createUrlTree(['/account-locked']);
    }
    if (code === 'ACCOUNT_SUSPENDED') {
      const details = typeof body['details'] === 'object' && body['details'] !== null
        ? (body['details'] as Record<string, unknown>)
        : {};
      const until = details['suspendedUntil'] ?? body['suspendedUntil'];
      return typeof until === 'string' && until.trim()
        ? router.createUrlTree(['/account-suspended'], {
            queryParams: { until: until.trim() },
          })
        : router.createUrlTree(['/account-suspended']);
    }
    return router.createUrlTree(['/forbidden']);
  }
  if (error?.status === 404) {
    // Endpoint bằng chứng chưa được Backend/Gateway công bố.
    return router.createUrlTree(['/blocked-authorization']);
  }
  return router.createUrlTree(['/server-error']);
}

/**
 * Guard giao diện của System Portal (H-01).
 * Xác thực phiên đồng thời kiểm tra bằng chứng System membership qua
 * contract Backend thật /api/v1/authorization/views; /api/v1/me chỉ trả
 * MerchantSessionResponse nên không đủ chứng minh actor hệ thống.
 * Guard không thay thế Backend Authorization từng API.
 */
export const systemAuthGuard: CanActivateFn = (): Observable<boolean | UrlTree> => {
  const http = inject(HttpClient);
  const router = inject(Router);
  const session = inject(SystemSessionService);
  return http
    .get<WorkspaceViewsEvidence>(`${environment.backendUrl}/api/v1/authorization/views`, {
      withCredentials: true,
    })
    .pipe(
      map((evidence) => {
        const decision = decideAccess(evidence, router);
        if (decision === true) session.setViews(evidence); else session.clear();
        return decision;
      }),
      catchError((error: GuardHttpError) => {
        session.clear();
        return of(decideError(error, router));
      }),
    );
};
