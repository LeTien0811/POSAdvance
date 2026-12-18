import { AuthService } from './../services/merchants/auth.service';
import { AuthorizationFacade } from '../authorization/authorization.facade';
import { AuthzContextService } from '../authorization/authz-context.service';
import { policyForRoute } from '../../layouts/dashboard_layout/models/dashboard.navigation';
import { CanActivateChildFn } from '@angular/router';
import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthState } from '../../shared/interfaces/auth.interface';
import { map, catchError, defaultIfEmpty, switchMap } from 'rxjs/operators';
import { of } from 'rxjs';

export const authGuard: CanActivateFn = () => {
  const authService = inject(AuthService);
  const router = inject(Router);

  if (authService.currentAuthState() === AuthState.AUTHENTICATED) {
    return true;
  }

  return authService.verifySession().pipe(
    defaultIfEmpty(false),
    map((isAuthenticated) => {
      if (isAuthenticated) {
        if (authService.isinvitationId().length > 0) {
          return router.createUrlTree([`/staff-invitation/${authService.isinvitationId()}`]);
        }
        return true;
      }
      if (authService.sessionStatus() === 'ACCOUNT_RESTRICTED') return router.createUrlTree(['/workspace-start']);
      return router.createUrlTree(['/workspace-start']);
    }),
    catchError((err) => {
      if (err?.status === 401) {
        return of(router.createUrlTree(['/workspace-start']));
      }
      if (err?.status === 403 && (err?.error?.message === 'EMAIL_VERIFICATION_REQUIRED' || err?.error?.message === 'EMAIL_NOT_VERIFIED')) {
        return of(router.createUrlTree(['/verify-email']));
      }
      if (err?.status === 403) {
        return of(router.createUrlTree(['/forbidden']));
      }
      return of(router.createUrlTree(['/server-error']));
    }),
  );
};

export const wizardGuard: CanActivateFn = () => {
  const authService = inject(AuthService);
  const router = inject(Router);

  if (authService.currentAuthState() === AuthState.AUTHENTICATED) {
    return router.createUrlTree(['/dashboard']);
  }

  return authService.verifySession().pipe(
    defaultIfEmpty(false),
    map((isAuthenticated) => {
      if (isAuthenticated) {
        return router.createUrlTree(['/dashboard']);
      }
      if (authService.sessionStatus() === 'SETUP_AVAILABLE') return true;
      if (authService.sessionStatus() === 'ACCOUNT_RESTRICTED') return router.createUrlTree(['/workspace-start']);
      return router.createUrlTree(['/workspace-start']);
    }),
    catchError((err) => {
      if (err?.status === 401) {
        return of(router.createUrlTree(['/workspace-start']));
      }
      if (err?.status === 403 && (err?.error?.message === 'EMAIL_VERIFICATION_REQUIRED' || err?.error?.message === 'EMAIL_NOT_VERIFIED')) {
        return of(router.createUrlTree(['/verify-email']));
      }
      if (err?.status === 403) {
        return of(router.createUrlTree(['/forbidden']));
      }
      return of(router.createUrlTree(['/server-error']));
    }),
  );
};

export const permissionGuard: CanActivateChildFn = (route, state) => {
  const facade = inject(AuthorizationFacade);
  const authz = inject(AuthzContextService);
  const auth = inject(AuthService);
  const router = inject(Router);

  const path = state.url.split(/[?#]/)[0].replace(/\/+$/, '');

  // Workspace landing dùng để chọn workspace.
  if (path === '/dashboard') {
    return true;
  }

  // DEC-QA-UI-09: Group context hợp lệ vào Dashboard Shell thống nhất;
  // Sidebar Workspace Selector là cơ chế chuyển Merchant/Store.
  // Route nghiệp vụ Merchant/Store khi chưa chọn Merchant quay về Workspace Home.
  if (!auth.activeMerchantId()) {
    const groupRoutes = ['/dashboard/workspace', '/dashboard/business', '/dashboard/group/capabilities'];
    if (!(auth.groupWorkspace() || auth.groupInfo())) {
      return router.createUrlTree(['/workspace-start']);
    }
    if (!groupRoutes.includes(path)) {
      return router.createUrlTree(['/dashboard/workspace']);
    }
  }

  // Load authoritative authorization trước khi kiểm tra route.
  return facade.ensureLoaded().pipe(
    defaultIfEmpty(null),

    switchMap((snapshot) => {
      if (!snapshot || !facade.ready()) {
        return auth.verifySession().pipe(
          map(() => auth.sessionStatus() === 'ACCOUNT_RESTRICTED'
            ? router.createUrlTree(['/workspace-start'])
            : router.createUrlTree(['/forbidden'])),
          catchError(() => of(router.createUrlTree(['/forbidden']))),
        );
      }

      const contextType = facade.context.contextType();

      const policy = policyForRoute(state.url, contextType);

      // WC-04: phân biệt lý do chặn cho màn hình trạng thái trống;
      // route /forbidden không qua guard này nên không vòng lặp,
      // queryParams giữ lý do qua F5.
      const reason = authz.denyReason(policy);
      return of(reason === null
        ? true
        : router.createUrlTree(['/forbidden'], { queryParams: { reason } }));
    }),

    catchError((err) => {
      // WC-04: ngữ cảnh bị thu hồi đã có modal xác thực lại ở
      // AppComponent; guard trả false giữ yên, không đá modal.
      const code = err?.error?.status;
      if (err?.status === 403 && (code === 'WORKSPACE_CONTEXT_INVALID' || code === 'WORKSPACE_CONTEXT_REVOKED')) {
        return of(false);
      }
      return of(router.createUrlTree(['/forbidden']));
    }),
  );
};
