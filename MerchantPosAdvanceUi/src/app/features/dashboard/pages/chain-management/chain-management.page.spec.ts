import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { Subject, of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { AuthorizationFacade } from '../../../../core/authorization/authorization.facade';
import { WorkspaceRequestContext } from '../../../../core/services/merchants/workspace-request-context.service';
import { ApiService } from '../../../../core/services/systems/api.service';
import { policyForRoute } from '../../../../layouts/dashboard_layout/models/dashboard.navigation';
import { ChainManagementPage } from './chain-management.page';

describe('Quản lý Chuỗi Kinh Doanh', () => {
  const active = {merchantId: 'm1', displayName: 'Chuỗi Một', taxCode: '123', status: 'ACTIVE' as const, canManageStatus: true};
  const paused = {merchantId: 'm2', displayName: 'Chuỗi Hai', taxCode: null, status: 'SUSPENDED' as const, canManageStatus: false};
  let context: WorkspaceRequestContext;
  const get = vi.fn();
  const patch = vi.fn();
  const activateWorkspace = vi.fn();
  const navigateByUrl = vi.fn();
  const canAccess = vi.fn();
  const can = vi.fn();

  beforeEach(() => {
    vi.resetAllMocks();
    canAccess.mockReturnValue(true);
    can.mockReturnValue(true);
    get.mockReturnValue(of([active, paused]));
    TestBed.configureTestingModule({
      imports: [ChainManagementPage],
      providers: [
        {provide: AuthorizationFacade, useValue: {
          ready: signal(true), subjectId: signal('person'), membershipId: signal('membership'),
          can, canAccess, activateWorkspace, landingRoute: () => '/dashboard/workspace',
        }},
        {provide: ApiService, useValue: {get, patch}},
        {provide: Router, useValue: {navigateByUrl}},
      ],
    });
    context = TestBed.inject(WorkspaceRequestContext);
    context.setContext('GROUP', 'g1');
  });

  it('restricts menu/guard policy to GROUP plus MERCHANT_DIRECTORY', () => {
    expect(policyForRoute('/dashboard/chain-management', 'GROUP').allOf).toEqual(['MERCHANT_DIRECTORY']);
    expect(policyForRoute('/dashboard/chain-management', 'MERCHANT').unsupported).toBe(true);
    expect(policyForRoute('/dashboard/chain-management', 'STORE').unsupported).toBe(true);
    context.setContext('MERCHANT', 'm1');
    const fixture = TestBed.createComponent(ChainManagementPage);
    fixture.detectChanges();
    expect(get).not.toHaveBeenCalled();
  });

  it('loads display rows and filters suspended without presenting a per-row forbidden action', () => {
    const fixture = TestBed.createComponent(ChainManagementPage);
    fixture.detectChanges();
    expect(get).toHaveBeenCalledExactlyOnceWith('/api/v1/merchants/manage');
    const root: HTMLElement = fixture.nativeElement;
    expect(root.textContent).toContain('Chuỗi Một');
    expect(root.textContent).toContain('Chuỗi Hai');
    fixture.componentInstance.filter.set('SUSPENDED');
    fixture.detectChanges();
    expect(root.textContent).not.toContain('Chuỗi Một');
    expect(root.textContent).toContain('Chuỗi Hai');
    expect(root.querySelector('tbody')?.textContent).not.toContain('Khôi phục');
    expect(root.querySelector('tbody')?.textContent).not.toContain('Quản lý Điểm Kinh Doanh');
  });

  it('requires scoped row permission and explicit reason; updates only verified returned target/status', () => {
    const fixture = TestBed.createComponent(ChainManagementPage);
    fixture.detectChanges();
    const page = fixture.componentInstance;
    page.change(paused);
    expect(page.target()).toBeNull();
    page.change(active);
    page.reason.set('   '); page.save();
    expect(patch).not.toHaveBeenCalled();
    patch.mockReturnValue(throwError(() => ({ status: 403 })));
    page.reason.set('  Đang đối soát '); page.save();
    expect(patch).toHaveBeenCalledExactlyOnceWith('/api/v1/merchants/m1/status', {status: 'SUSPENDED', reason: 'Đang đối soát'});
    expect(page.rows()[0].status).toBe('ACTIVE');
    expect(page.statusError()).toContain('Không được phép');
  });

  it('selects the exact active authorized Merchant and does not navigate on mismatched verification', () => {
    const fixture = TestBed.createComponent(ChainManagementPage);
    fixture.detectChanges();
    const page = fixture.componentInstance;
    page.openStores(paused);
    expect(activateWorkspace).not.toHaveBeenCalled();
    activateWorkspace.mockReturnValueOnce(of({merchantId: 'other', workingContext: {contextType: 'MERCHANT', merchantId: 'other'}}));
    page.openStores(active);
    expect(navigateByUrl).not.toHaveBeenCalled();
    activateWorkspace.mockReturnValueOnce(of({merchantId: 'm1', workingContext: {contextType: 'MERCHANT', merchantId: 'm1'}}));
    page.openStores(active);
    expect(activateWorkspace).toHaveBeenLastCalledWith('m1');
    expect(navigateByUrl).toHaveBeenCalledExactlyOnceWith('/dashboard/stores/list');
  });

  it('discards a list response when GROUP changes', () => {
    const stale = new Subject<typeof active[]>();
    get.mockReturnValueOnce(stale);
    const fixture = TestBed.createComponent(ChainManagementPage);
    fixture.detectChanges();
    context.invalidateRequests();
    context.setContext('MERCHANT', 'm1');
    stale.next([active]);
    fixture.detectChanges();
    expect(fixture.componentInstance.rows()).toEqual([]);
  });
});
