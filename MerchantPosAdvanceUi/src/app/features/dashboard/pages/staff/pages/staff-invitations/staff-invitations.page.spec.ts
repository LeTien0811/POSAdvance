import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { StaffInvitationService } from '../../../../../../core/services/merchants/staff-invitation.service';
import { StaffInvitationsPage } from './staff-invitations.page';

describe('StaffInvitationsPage', () => {
  it('does not retry 403 until requested and reloads once when the Merchant changes', () => {
    const merchantId = signal('merchant-1');
    const list = vi.fn().mockReturnValue(throwError(() => ({ status: 403 })));
    const approvalInbox = vi.fn().mockReturnValue(of([]));
    TestBed.configureTestingModule({
      imports: [StaffInvitationsPage],
      providers: [
        { provide: AuthorizationFacade, useValue: {
          can: () => true,
          canAccess: () => false,
          membershipId: signal('member-1'),
          membershipScope: signal('GROUP'),
          ready: signal(true),
          context: { merchantId, currentStoreId: signal(null), stores: signal([]) },
        } },
        { provide: StaffInvitationService, useValue: { list, approvalInbox } },
      ],
    });
    const fixture = TestBed.createComponent(StaffInvitationsPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(list).toHaveBeenCalledTimes(1);
    expect(approvalInbox).toHaveBeenCalledTimes(1);
    expect(fixture.componentInstance.error()).toContain('không có quyền');

    fixture.nativeElement.querySelector('[role="alert"] button').click();
    fixture.detectChanges();
    expect(list).toHaveBeenCalledTimes(2);
    expect(approvalInbox).toHaveBeenCalledTimes(1);

    merchantId.set('merchant-2');
    fixture.detectChanges();
    expect(list).toHaveBeenCalledTimes(3);
    expect(approvalInbox).toHaveBeenCalledTimes(2);
  });
  it('requests Store candidates and reuses the idempotency key with the canonical work term on retry', () => {
    const roleCandidates = vi.fn().mockReturnValue(of({
      timeZoneId: 'Asia/Ho_Chi_Minh',
      roles: [{ roleId: 'store-role', name: 'Thu ngân', roleScope: 'STORE', version: 1 }],
    }));
    const createStore = vi.fn().mockReturnValue(throwError(() => ({ status: 500 })));
    const canAccess = vi.fn().mockReturnValue(false);
    TestBed.configureTestingModule({
      imports: [StaffInvitationsPage],
      providers: [
        { provide: AuthorizationFacade, useValue: {
          canAccess, can: () => false, ready: signal(true), membershipId: signal('member-1'),
          membershipScope: signal('GROUP'),
          context: { merchantId: signal('merchant-1'), currentStoreId: signal('store-1'), stores: signal([]) },
        } },
        { provide: StaffInvitationService, useValue: { roleCandidates, createStore } },
      ],
    });
    const page = TestBed.createComponent(StaffInvitationsPage).componentInstance;
    page.open('STORE');
    expect(roleCandidates).not.toHaveBeenCalled();

    canAccess.mockReturnValue(true);
    page.open('STORE');
    expect(roleCandidates).toHaveBeenCalledWith('STORE', 'store-1');
    expect(page.roles().map(role => role.roleId)).toEqual(['store-role']);
    page.firstName.set('An');
    page.lastName.set('Nguyễn');
    page.email.set('recipient@example.test');
    page.roleIds.set(['store-role']);
    page.workingStart.set('2026-12-16');
    page.invite();
    page.invite();
    expect(createStore).toHaveBeenCalledTimes(2);
    expect(createStore.mock.calls[0][1]).toMatchObject({
      roleIds: ['store-role'], workingStart: '2026-12-16', timeZoneId: 'Asia/Ho_Chi_Minh',
    });
    expect(createStore.mock.calls[0][2]).toBe(createStore.mock.calls[1][2]);
  });

});
