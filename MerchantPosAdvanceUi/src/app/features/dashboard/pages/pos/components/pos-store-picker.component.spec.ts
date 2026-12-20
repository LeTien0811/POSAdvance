import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Subject, of } from 'rxjs';
import { AuthorizationFacade } from '../../../../../core/authorization/authorization.facade';
import { PosStorePickerComponent, savePosStorePreference } from './pos-store-picker.component';

describe('POS Store picker', () => {
  const chosen = { type: 'STORE', id: 'store-1', name: 'Điểm QA', merchantId: 'merchant-1', merchantName: 'Chuỗi QA' };
  const workspaceTargets = vi.fn();
  const activateWorkspace = vi.fn();
  const stores = signal<{storeId: string; storeName: string}[]>([]);

  beforeEach(() => {
    sessionStorage.clear();
    stores.set([]);
    workspaceTargets.mockReset().mockReturnValue(of({ items: [chosen], totalElements: 1 }));
    activateWorkspace.mockReset().mockReturnValue(of(null));
    TestBed.configureTestingModule({
      imports: [PosStorePickerComponent],
      providers: [
        provideRouter([]),
        {
          provide: AuthorizationFacade,
          useValue: {
            subjectId: signal('actor-1'), membershipId: signal('member-1'), membershipDomain: signal('MERCHANT'), merchantId: signal('merchant-1'),
            context: { stores }, workspaceTargets, activateWorkspace, canAtStore: vi.fn(() => false),
          },
        },
      ],
    });
  });

  function start(restorePreferred = true) {
    const fixture = TestBed.createComponent(PosStorePickerComponent);
    fixture.componentRef.setInput('enabled', true);
    fixture.componentRef.setInput('restorePreferred', restorePreferred);
    fixture.detectChanges();
    return fixture;
  }

  it('nạp danh sách backend và đợi xác minh khi chọn Vào trang bán hàng', () => {
    const active = new Subject<unknown>();
    activateWorkspace.mockReturnValueOnce(active);
    const fixture = start();
    expect(workspaceTargets).toHaveBeenCalledExactlyOnceWith('STORE', '', 0, 20);
    expect(activateWorkspace).not.toHaveBeenCalled();
    fixture.componentInstance.selected.set('store-foreign');
    fixture.componentInstance.open(new Event('submit'));
    expect(activateWorkspace).not.toHaveBeenCalled();
    fixture.componentInstance.selected.set('store-1');
    fixture.componentInstance.open(new Event('submit'));
    expect(activateWorkspace).toHaveBeenCalledExactlyOnceWith('merchant-1', 'store-1', {
      membershipId: 'member-1', membershipDomain: 'MERCHANT',
    });
    expect(fixture.componentInstance.entering()).toBe(true);
    fixture.componentRef.setInput('enabled', false);
    fixture.detectChanges();
    active.next(null);
    active.complete();
    expect(fixture.componentInstance.started()).toBe(true);
    expect(fixture.componentInstance.error()).toContain('Không xác minh được Điểm');
  });

  it('chỉ thử khôi phục Điểm lưu thuộc đúng actor/Chuỗi và snapshot máy chủ', () => {
    savePosStorePreference('actor-1', 'merchant-1', 'member-1', 'store-1');
    stores.set([{ storeId: 'store-1', storeName: 'Điểm QA' }]);
    start();
    expect(activateWorkspace).toHaveBeenCalledExactlyOnceWith('merchant-1', 'store-1', {
      membershipId: 'member-1', membershipDomain: 'MERCHANT',
    });
    expect(workspaceTargets).toHaveBeenCalledExactlyOnceWith('STORE', '', 0, 20);
  });

  it('không tự chọn lại Điểm khi thu ngân chủ động rời Điểm trong cùng màn POS', () => {
    savePosStorePreference('actor-1', 'merchant-1', 'member-1', 'store-1');
    stores.set([{ storeId: 'store-1', storeName: 'Điểm QA' }]);
    start(false);
    expect(activateWorkspace).not.toHaveBeenCalled();
    expect(workspaceTargets).toHaveBeenCalledTimes(1);
  });

  it('không tự chọn Store đã lưu của tài khoản khác', () => {
    savePosStorePreference('other-actor', 'merchant-1', 'member-1', 'store-1');
    stores.set([{ storeId: 'store-1', storeName: 'Điểm QA' }]);
    start();
    expect(activateWorkspace).not.toHaveBeenCalled();
    expect(workspaceTargets).toHaveBeenCalledTimes(1);
  });
});
