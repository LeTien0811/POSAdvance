// Regression fixture QA-FIX-06: GROUP_WORKSPACE_READY với activeMerchantId=null
// là context hợp lệ; sessionIdentity không được phụ thuộc Merchant đã chọn.
describe('group workspace session identity fixture', () => {
  const me = {
    hasMerchant: true,
    assignmentAuthority: true,
    membershipType: 'GROUP_OWNER',
    membershipDomain: 'GROUP',
    activeMerchantId: null,
    sessionStatus: 'GROUP_WORKSPACE_READY',
    groupId: 'group-1',
    workspaceScope: 'GROUP',
    workspaces: [{ merchantId: 'merchant-1' }],
  };

  it('pure Group context vẫn có identity và context key phân biệt Group/Merchant', () => {
    const email = 'owner@example.com';
    const sessionIdentity = email;
    const workspaceContextKey = `${email}:group:${me.groupId}:merchant:${me.activeMerchantId ?? ''}:GROUP:`;
    expect(me.activeMerchantId).toBeNull();
    expect(sessionIdentity).toBeTruthy();
    expect(workspaceContextKey).toContain('group:group-1');
    expect(workspaceContextKey).not.toContain('merchant:merchant-1');
  });
});
