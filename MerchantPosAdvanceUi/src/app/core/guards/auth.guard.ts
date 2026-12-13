import { AuthService } from './../services/merchants/auth.service';
import { AuthorizationFacade } from '../authorization/authorization.facade';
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
  const authz = inject(AuthorizationFacade);
  const auth = inject(AuthService);
  const router = inject(Router);

  const path = state.url.split(/[?#]/)[0].replace(/\/+$/, '');

  // Workspace landing dùng để chọn workspace.
  if (path === '/dashboard') {
    return true;
  }

  // Chưa chọn workspace hợp lệ.
  if (!auth.activeMerchantId()) {
    return router.createUrlTree([auth.groupWorkspace() ? '/workspace-start' : '/dashboard']);
  }

  // Load authoritative authorization trước khi kiểm tra route.
  return authz.ensureLoaded().pipe(
    defaultIfEmpty(null),

    switchMap((snapshot) => {
      if (!snapshot || !authz.ready()) {
        return auth.verifySession().pipe(
          map(() => auth.sessionStatus() === 'ACCOUNT_RESTRICTED'
            ? router.createUrlTree(['/workspace-start'])
            : router.createUrlTree(['/forbidden'])),
          catchError(() => of(router.createUrlTree(['/forbidden']))),
        );
      }

      const contextType = authz.context.contextType();

      const policy = policyForRoute(state.url, contextType);

      const allowed = authz.canAccess(policy);

      console.log('[PermissionGuard]', {
        url: state.url,
        contextType,
        ready: authz.ready(),
        policy,
        allowed,
      });

      return of(allowed ? true : router.createUrlTree(['/forbidden']));
    }),

    catchError((error) => {
      console.error('[PermissionGuard Error]', error);

      return of(router.createUrlTree(['/forbidden']));
    }),
  );
};
