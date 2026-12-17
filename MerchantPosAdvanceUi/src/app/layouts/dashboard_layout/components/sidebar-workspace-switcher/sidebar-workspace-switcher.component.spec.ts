import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { signal } from '@angular/core';
import { of, Subject } from 'rxjs';
import { describe, expect, it, beforeEach, vi } from 'vitest';
import {
  SidebarWorkspaceSwitcherComponent,
  workspaceCompositeKey,
} from './sidebar-workspace-switcher.component';
import { AuthService, MerchantWorkspace } from '../../../../core/services/merchants/auth.service';
import { AuthorizationFacade } from '../../../../core/authorization/authorization.facade';
import { WorkspaceAuthorization } from '../../../../core/authorization/authorization.model';

describe('WS-PKG-01 — SidebarWorkspaceSwitcherComponent', () => {
  let fixture: ComponentFixture<SidebarWorkspaceSwitcherComponent>;
  let component: SidebarWorkspaceSwitcherComponent;
  let router: Router;

  const choices = signal<MerchantWorkspace[]>([]);
  const activeWorkspace = signal<MerchantWorkspace | null>(null);
  const groupInfo = signal<{ id: string; name: string } | null>(null);
  const isBusiness = signal(false);
  const merchantName = signal('Cửa Hàng Test E2E');

  const stores = signal<{ storeId: string; storeName: string }[]>([]);
  const currentStoreId = signal<string | null>(null);
  const currentStoreName = signal('Chi Nhánh Test E2E 2');
  const isMerchantScope = signal(true);
  const contextType = signal<'STORE' | 'MERCHANT' | 'BUSINESS' | 'UNRESOLVED'>('MERCHANT');
  const merchantViewAllowed = signal(true);

  const authStub = {
    merchantChoices: choices,
    activeWorkspace,
    groupInfo,
    isBusiness,
    merchantName,
    enterGroupSpace: vi.fn(),
  };

  const authzStub = {
    context: {
      stores,
      currentStoreId,
      currentStoreName,
      isMerchantScope,
      contextType,
      merchantViewAllowed,
      setCurrentStore: vi.fn().mockReturnValue(true),
      selectMerchantScope: vi.fn().mockReturnValue(true),
    },
    directoryContext: vi.fn(),
    activateWorkspace: vi.fn(),
    activateGroupWorkspace: vi.fn(),
    invalidate: vi.fn(),
    landingRoute: signal('/dashboard/workspace'),
  };

  beforeEach(async () => {
    choices.set([
      {
        merchantId: 'mrc-1',
        displayName: 'Cửa Hàng Test E2E',
        membershipId: 'mem-1',
        membershipType: 'GROUP_OWNER',
        membershipDomain: 'GROUP',
        storeId: null,
      },
      {
        merchantId: 'mrc-2',
        displayName: 'Đơn Vị B',
        membershipId: 'mem-1',
        membershipType: 'GROUP_OWNER',
        membershipDomain: 'GROUP',
        storeId: null,
      },
    ]);
    activeWorkspace.set(choices()[0]);
    groupInfo.set({ id: 'grp-1', name: 'Hệ Thống Test E2E' });
    isBusiness.set(false);
    stores.set([
      { storeId: 'str-1', storeName: 'Cửa Hàng Test E2E' },
      { storeId: 'str-2', storeName: 'Chi Nhánh Test E2E 2' },
    ]);
    currentStoreId.set(null);
    isMerchantScope.set(true);
    contextType.set('MERCHANT');
    merchantViewAllowed.set(true);
    vi.clearAllMocks();

    await TestBed.configureTestingModule({
      imports: [SidebarWorkspaceSwitcherComponent],
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: authStub },
        { provide: AuthorizationFacade, useValue: authzStub },
      ],
    }).compileComponents();

    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);

    fixture = TestBed.createComponent(SidebarWorkspaceSwitcherComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('hides switcher dropdown for single fixed-store staff without forcing re-selection', () => {
    groupInfo.set(null);
    choices.set([
      {
        merchantId: 'mrc-1',
        displayName: 'Cửa Hàng Test E2E',
        membershipId: 'mem-store',
        membershipType: 'STORE_STAFF',
        membershipDomain: 'STORE',
        storeId: 'str-2',
      },
    ]);
    activeWorkspace.set(choices()[0]);
    merchantViewAllowed.set(false);
    isMerchantScope.set(false);
    contextType.set('STORE');
    stores.set([{ storeId: 'str-2', storeName: 'Chi Nhánh Test E2E 2' }]);
    currentStoreId.set('str-2');
    fixture.detectChanges();

    expect(component.isSingleFixedStore()).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('Chi Nhánh Test E2E 2');
    expect(fixture.nativeElement.querySelector('button[aria-controls="sidebar-workspace-tree"]')).toBeNull();
  });

  it('differentiates workspaces sharing the same merchantId with composite key and sends canonical selectors on expand & switch', () => {
    const dualChoices: MerchantWorkspace[] = [
      {
        merchantId: 'mrc-1',
        displayName: 'Đơn vị chung',
        membershipId: 'mem-mrc',
        membershipType: 'MERCHANT_STAFF',
        membershipDomain: 'MERCHANT',
        storeId: null,
      },
      {
        merchantId: 'mrc-1',
        displayName: 'Đơn vị chung',
        membershipId: 'mem-store',
        membershipType: 'STORE_STAFF',
        membershipDomain: 'STORE',
        storeId: 'str-2',
      },
    ];
    choices.set(dualChoices);
    activeWorkspace.set(dualChoices[0]);
    fixture.detectChanges();

    expect(workspaceCompositeKey(dualChoices[0])).not.toBe(workspaceCompositeKey(dualChoices[1]));
    expect(component.duplicateMerchantIds().has('mrc-1')).toBe(true);

    authzStub.directoryContext.mockReturnValue(
      of({
        merchantId: 'mrc-1',
        storeId: 'str-2',
        membershipId: 'mem-store',
        membershipType: 'STORE_STAFF',
        membershipDomain: 'STORE',
        membershipScope: 'STORE',
        owner: false,
        merchantViewAllowed: false,
        businessViewAllowed: false,
        stores: [{ storeId: 'str-2', storeName: 'Chi Nhánh Test E2E 2' }],
        availablePermissions: [],
        roles: [],
        permissions: [],
      } satisfies WorkspaceAuthorization),
    );

    component.toggleMerchantStores(dualChoices[1]);
    expect(authzStub.directoryContext).toHaveBeenCalledWith('mrc-1', {
      membershipId: 'mem-store',
      membershipDomain: 'STORE',
    });
    expect(component.merchantViewAllowedFor(dualChoices[1])).toBe(false);
    expect(component.storesFor(dualChoices[1]).length).toBe(1);

    // Chuyển sang Workspace thứ 2 phải mở modal xác nhận và gửi đủ selector canonical.
    authzStub.activateWorkspace.mockReturnValue(of({ merchantId: 'mrc-1', membershipId: 'mem-store' }));
    component.chooseStore(dualChoices[1], 'str-2');
    expect(component.pending()).not.toBeNull();

    component.confirmSwitch();
    expect(authzStub.activateWorkspace).toHaveBeenCalledWith('mrc-1', 'str-2', {
      membershipId: 'mem-store',
      membershipDomain: 'STORE',
      storeId: 'str-2',
    });
    expect(router.navigateByUrl).toHaveBeenCalledWith('/dashboard/workspace');
  });

  it('discards stale directoryContext response when user expands another workspace before first finishes', () => {
    const slow$ = new Subject<WorkspaceAuthorization>();
    const fast$ = new Subject<WorkspaceAuthorization>();
    authzStub.directoryContext.mockReturnValueOnce(slow$).mockReturnValueOnce(fast$);

    const thirdChoice: MerchantWorkspace = {
      merchantId: 'mrc-3',
      displayName: 'Đơn Vị C',
      membershipId: 'mem-1',
      membershipType: 'GROUP_OWNER',
      membershipDomain: 'GROUP',
      storeId: null,
    };
    choices.set([...choices(), thirdChoice]);
    fixture.detectChanges();

    component.toggleMerchantStores(choices()[1]);
    component.toggleMerchantStores(thirdChoice);

    // Response trễ của mrc-2 về sau -> không được ghi vào cache vì reqGen đã đổi.
    slow$.next({
      merchantId: 'mrc-2',
      storeId: null,
      membershipId: 'mem-1',
      membershipType: 'GROUP_OWNER',
      membershipDomain: 'GROUP',
      membershipScope: 'MERCHANT',
      owner: true,
      merchantViewAllowed: true,
      businessViewAllowed: false,
      stores: [{ storeId: 'str-stale', storeName: 'Stale Store' }],
      availablePermissions: [],
      roles: [],
      permissions: [],
    });

    expect(component.storesFor(choices()[1])).toEqual([]);
  });

  it('labels verified pure Group scope without treating it as an unselected Store', () => {
    activeWorkspace.set(null);
    isBusiness.set(false);
    isMerchantScope.set(false);
    contextType.set('BUSINESS');
    stores.set([]);
    fixture.detectChanges();
    expect(component.currentLocationLabel()).toBe('Hệ Thống Test E2E');
    expect(component.currentScopeLabel()).toBe('Hệ thống kinh doanh');
  });

  it('waits for authoritative Group activation before navigating to unified workspace', () => {
    const result = new Subject<Partial<WorkspaceAuthorization> | null>();
    authzStub.activateGroupWorkspace.mockReturnValue(result);
    component.enterGroupWorkspace();
    expect(authzStub.activateGroupWorkspace).toHaveBeenCalledOnce();
    expect(router.navigateByUrl).not.toHaveBeenCalled();
    result.next({ groupId: 'grp-1' });
    result.complete();
    expect(router.navigateByUrl).toHaveBeenCalledWith('/dashboard/workspace');
    expect(component.switching()).toBe(false);
  });

  it('uses the coordinator even when selecting a Store in the active Merchant', () => {
    const result = new Subject<Partial<WorkspaceAuthorization> | null>();
    authzStub.activateWorkspace.mockReturnValue(result);
    component.chooseStore(choices()[0], 'str-2');
    expect(authzStub.context.setCurrentStore).not.toHaveBeenCalled();
    expect(authzStub.activateWorkspace).toHaveBeenCalledWith('mrc-1', 'str-2', {
      membershipId: 'mem-1', membershipDomain: 'GROUP', storeId: null,
    });
    expect(router.navigateByUrl).not.toHaveBeenCalled();
    result.next({ merchantId: 'mrc-1', storeId: 'str-2' });
    result.complete();
    expect(router.navigateByUrl).toHaveBeenCalledWith('/dashboard/workspace');
  });

  it('does not navigate on a denied Merchant-scope activation', () => {
    currentStoreId.set('str-2');
    isMerchantScope.set(false);
    authzStub.activateWorkspace.mockReturnValue(of(null));
    component.chooseMerchantScope(choices()[0]);
    expect(authzStub.context.selectMerchantScope).not.toHaveBeenCalled();
    expect(authzStub.activateWorkspace).toHaveBeenCalledWith('mrc-1', undefined, {
      membershipId: 'mem-1', membershipDomain: 'GROUP', storeId: null,
    });
    expect(router.navigateByUrl).not.toHaveBeenCalled();
    expect(component.error()).toBeTruthy();
    expect(component.switching()).toBe(false);
  });
});
