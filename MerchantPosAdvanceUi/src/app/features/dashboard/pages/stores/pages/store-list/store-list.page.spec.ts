import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { ACTION_POLICIES } from '../../../../../../core/authorization/permissions';
import { StoreManagementService, type StoreItem } from '../../../../../../core/services/merchants/store-management.service';
import { NGXLogger } from '../../../../../../core/services/systems/logger.service';
import { StoreListPage } from './store-list.page';

describe('Store status authorization', () => {
  const row = {storeId: 's-1', status: 'INACTIVE'} as StoreItem;
  const canAccess = vi.fn();
  const toggleStoreStatus = vi.fn();
  const getStoresPaged = vi.fn();

  beforeEach(() => {
    vi.resetAllMocks();
    getStoresPaged.mockReturnValue(of({items: [], totalElements: 0}));
    TestBed.configureTestingModule({
      imports: [StoreListPage],
      providers: [
        {provide: AuthorizationFacade, useValue: {canAccess}},
        {provide: StoreManagementService, useValue: {toggleStoreStatus, getStoresPaged}},
        {provide: NGXLogger, useValue: {error: vi.fn()}},
      ],
    });
  });

  it('separates lifecycle permission from profile edit and retains Merchant owner scope', () => {
    expect(ACTION_POLICIES.STORE_CHANGE_STATUS).toEqual({
      contexts: ['MERCHANT'], ownerOnly: true, allOf: ['STORE_LIFECYCLE_MANAGEMENT'],
    });
    expect(ACTION_POLICIES.STORE_UPDATE.allOf).toEqual(['STORE_MANAGEMENT']);
    canAccess.mockImplementation(policy => policy === ACTION_POLICIES.STORE_UPDATE);
    const page = TestBed.createComponent(StoreListPage).componentInstance;
    page.toggleStatus(row);
    expect(toggleStoreStatus).not.toHaveBeenCalled();
  });

  it('requests inactive inventory of Stores only with lifecycle authority, preserving the explicit status filter', () => {
    const page = TestBed.createComponent(StoreListPage).componentInstance;
    canAccess.mockReturnValue(false);
    page.loadData();
    expect(getStoresPaged.mock.lastCall?.[1]).toBe(false);
    page.selectedFilter.set('INACTIVE');
    page.loadData();
    expect(page.selectedFilter()).toBe('ALL');
    expect(getStoresPaged.mock.lastCall?.[0].filters).toBeUndefined();
    canAccess.mockImplementation(policy => policy === ACTION_POLICIES.STORE_CHANGE_STATUS);
    page.loadData();
    expect(getStoresPaged.mock.lastCall?.[1]).toBe(true);
    page.selectedFilter.set('INACTIVE');
    page.loadData();
    expect(getStoresPaged.mock.lastCall?.[0].filters.status).toBe('INACTIVE');
    expect(getStoresPaged.mock.lastCall?.[1]).toBe(true);
    page.selectedFilter.set('ACTIVE');
    page.loadData();
    expect(getStoresPaged.mock.lastCall?.[1]).toBe(false);
  });

  it('reports denial and updates local status only after an authorized successful response', () => {
    canAccess.mockImplementation(policy => policy === ACTION_POLICIES.STORE_CHANGE_STATUS);
    toggleStoreStatus.mockReturnValueOnce(throwError(() => ({ status: 403 }))).mockReturnValueOnce(of(null));
    const page = TestBed.createComponent(StoreListPage).componentInstance;
    page.stores.set([row]);
    page.toggleStatus(row);
    expect(page.statusError()).toContain('không có quyền');
    expect(page.stores()[0].status).toBe('INACTIVE');
    page.toggleStatus(row);
    expect(toggleStoreStatus).toHaveBeenLastCalledWith('s-1', 'ACTIVE');
    expect(page.statusError()).toBeNull();
    expect(page.stores()[0].status).toBe('ACTIVE');
  });
});
