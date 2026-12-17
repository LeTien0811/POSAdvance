import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { ApiService } from '../systems/api.service';
import { AuthService } from './auth.service';

// Regression QA-FIX-06 với AuthService thật: GROUP_WORKSPACE_READY,
// activeMerchantId=null là context hợp lệ (runtime LOC04).
describe('pure Group workspace identity (real AuthService)', () => {
  it('sessionIdentity không phụ thuộc Merchant đã chọn', () => {
    const api = { get: vi.fn().mockReturnValue(of({
      hasMerchant: true, assignmentAuthority: true,
      merchantData: { email: 'owner@example.com' },
      membershipType: 'GROUP_OWNER', membershipDomain: 'GROUP',
      activeMerchantId: null, sessionStatus: 'GROUP_WORKSPACE_READY',
      groupId: 'group-1', groupName: 'Group 1', workspaceScope: 'GROUP',
      workspaces: [{ merchantId: 'merchant-1', membershipId: 'm1', displayName: 'M1', membershipType: 'GROUP_OWNER' }],
    })) };
    TestBed.configureTestingModule({ providers: [{ provide: ApiService, useValue: api }] });
    const auth = TestBed.inject(AuthService);
    auth.verifySession().subscribe();
    expect(auth.activeMerchantId()).toBeNull();
    expect(auth.sessionIdentity()).toBe('owner@example.com');
    expect(auth.workspaceContextKey()).toContain('group:group-1');
    expect(auth.workspaceContextKey()).not.toContain('merchant:merchant-1');
  });
});
