import { POS_ACCESS_POLICY, STAFF_ASSIGN_POLICY, STAFF_INVITE_POLICY } from './permissions';

// QA-FIX-03: backend enforces MEMBERSHIP_INVITATION + ROLE_ASSIGNMENT (plus
// server-side grant authority). ROLE_DELEGATE has no backend consumer/grant/
// ViewAction registration and must not gate the invite/assign actions.
describe('staff invitation action policies', () => {
  it('invite requires invitation + role assignment only', () => {
    expect([...STAFF_INVITE_POLICY.allOf]).toEqual([
      'MEMBERSHIP_INVITATION',
      'ROLE_ASSIGNMENT',
    ]);
  });

  it('assign requires role directory + role assignment only', () => {
    expect([...STAFF_ASSIGN_POLICY.allOf]).toEqual([
      'ROLE_DIRECTORY',
      'ROLE_ASSIGNMENT',
    ]);
  });
});

// QA-FIX-05: POS journey is gated by POS_OPERATION + Store access/shift
// server-side; admin catalog permissions must not block Sales/Cashier presets.
describe('POS access policy', () => {
  it('requires POS_OPERATION only in STORE context', () => {
    expect([...POS_ACCESS_POLICY.allOf]).toEqual(['POS_OPERATION']);
    expect([...POS_ACCESS_POLICY.contexts]).toEqual(['STORE']);
  });
});
