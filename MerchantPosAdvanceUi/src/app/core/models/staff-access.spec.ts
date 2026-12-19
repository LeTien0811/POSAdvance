import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { ApiService } from '../services/systems/api.service';
import { RoleManagementService } from '../services/merchants/role-management.service';
import { StaffInvitationService } from '../services/merchants/staff-invitation.service';
import { AuthService } from '../services/merchants/auth.service';
import { AuthorizationFacade } from '../authorization/authorization.facade';
import { AuthzContextService } from '../authorization/authz-context.service';
import { StoreContextService } from '../services/merchants/store-context.service';
import { RoleManagementApi } from '../../features/dashboard/pages/staff/pages/role-management/role-management.api';
import { permissionPreview, permissionGroups, AssignableRole, SystemPermission, BusinessRoleDefinition } from './staff-access.model';
import { RoleManagementPage } from '../../features/dashboard/pages/staff/pages/role-management/role-management.page';
import { StaffInvitationsPage } from '../../features/dashboard/pages/staff/pages/staff-invitations/staff-invitations.page';
import { PERMISSIONS as P } from '../authorization/permissions';
import { AuthorizationInvalidationService } from '../authorization/authorization-invalidation.service';

const permission = (code: string, resource = 'PRODUCT'): SystemPermission => ({permissionId: code, code, resource, action: 'READ', description: code, status: 'ACTIVE', permissionScope: 'MERCHANT', grantable: true, delegable: true});
const role = (id: string, codes: string[]): AssignableRole => ({roleId:id, code:id, name:id, roleScope:'MERCHANT', version:2, permissions:codes.map(code => permission(code))});

describe('Staff permission matrix and real API contracts', () => {
  let api: any;
  beforeEach(() => {api = {get:vi.fn(),post:vi.fn().mockReturnValue(of({})),put:vi.fn().mockReturnValue(of({}))}; TestBed.configureTestingModule({providers:[{provide:ApiService,useValue:api}]});});
  it('unions any number of selected roles, deduplicates overlap and ignores unselected roles', () => {
    const roles = [role('cash',[P.PRODUCT.CATALOG, P.ORDER.POS_OPERATION]),role('stock',[P.PRODUCT.CATALOG, P.INVENTORY.OVERVIEW]),role('report',[P.ORDER.SALES_REPORT]),role('other',[P.FINANCE.PAYMENT_DIRECTORY])];
    expect(permissionPreview(roles,['cash','stock','report','stock'])).toEqual([P.INVENTORY.OVERVIEW, P.ORDER.POS_OPERATION, P.ORDER.SALES_REPORT, P.PRODUCT.CATALOG].sort());
    expect(permissionPreview(roles,[])).toEqual([]);
  });
  it('groups source definitions by resource without changing their status or delegability', () => {
    const inactive = {...permission(P.PRODUCT.MANAGEMENT), status:'INACTIVE',delegable:false};
    expect(permissionGroups([permission(P.ORDER.DIRECTORY,'ORDER'),inactive])).toEqual([{resource:'ORDER',permissions:[permission(P.ORDER.DIRECTORY,'ORDER')]},{resource:'PRODUCT',permissions:[inactive]}]);
  });
  it('loads every catalog page rather than silently dropping permissions after page one', () => {
    api.get.mockImplementation((_url: string, params: any) => of({content:[permission('P'+params.page)],totalPages:3}));
    let codes: string[] = []; TestBed.inject(RoleManagementService).catalog().subscribe(items => codes=items.map(p=>p.code));
    expect(codes).toEqual(['P0','P1','P2']); expect(api.get).toHaveBeenCalledTimes(3);
  });
  it('preserves optimistic version and deduplicates multi-role and Store commands', () => {
    TestBed.inject(RoleManagementService).replaceRoles('staff/id',['a','b','a'],7).subscribe();
    expect(api.put).toHaveBeenCalledWith('/api/v1/membership-roles/staff/staff%2Fid/roles',{roleIds:['a','b'],version:7,storeId:undefined},expect.anything());
    expect(api.put.mock.calls[0][2].get('Idempotency-Key')).toBeTruthy();
    const key = '1bcd5bc0-3e46-4ca4-9d8c-8066070b562e';
    TestBed.inject(StaffInvitationService).create({firstName:'A',lastName:'B',email:'a@example.test',phone:'',roleIds:['a','a'],storeIds:['s','s'],membershipScope:'MERCHANT',workingStart:'2026-12-18',timeZoneId:'Asia/Ho_Chi_Minh'},key).subscribe();
    expect(api.post.mock.calls[0][1]).toMatchObject({roleIds:['a'],storeIds:['s'],workingStart:'2026-12-18',timeZoneId:'Asia/Ho_Chi_Minh'});
    expect(api.post.mock.calls[0][2].get('Idempotency-Key')).toBe(key);
  });
});

describe('Role editor and canonical single-role invitation policies', () => {
  let roleApi: any; let invites: any; let authorization: any; let allowed: Set<string>;
  beforeEach(() => {
    allowed = new Set(Object.values(P.AUTHORIZATION));
    authorization = {can:(code:string)=>allowed.has(code),canAccess:()=>true,isOwner:()=>false,ready:()=>true,membershipScope:()=> 'MERCHANT',membershipId:()=> 'member',refresh:()=>of(null),context:{stores:signal([{storeId:'s',storeName:'Store'}]),currentStoreId:signal<string|null>(null),merchantId:signal('merchant')}};
    roleApi = {listRoles:vi.fn().mockReturnValue(of({rows:[],total:0})),allPermissionOptions:vi.fn().mockReturnValue(of([permission(P.PRODUCT.CATALOG)])),replacementCandidates:vi.fn().mockReturnValue(of([])),create:vi.fn().mockReturnValue(of({})),update:vi.fn(),changeStatus:vi.fn(),history:vi.fn().mockReturnValue(of({rows:[],total:0}))};
    invites = {create:vi.fn().mockReturnValue(of({})),list:vi.fn().mockReturnValue(of({content:[],totalElements:0})),roleCandidates:vi.fn().mockImplementation((scope:string,storeId?:string)=>of({timeZoneId:'Asia/Ho_Chi_Minh',roles:scope==='STORE'&&storeId!=='s'?[]:[{roleId:'a',name:'A',roleScope:scope,version:2},{roleId:'b',name:'B',roleScope:scope,version:2}]}))};
    TestBed.configureTestingModule({providers:[{provide:AuthorizationFacade,useValue:authorization},{provide:StaffInvitationService,useValue:invites},{provide:RoleManagementApi,useValue:roleApi},{provide:AuthzContextService,useValue:{can:(code:string)=>allowed.has(code),canAny:(codes:readonly string[])=>codes.some(code=>allowed.has(code))}},{provide:StoreContextService,useValue:{contextType:signal('MERCHANT'),groupId:signal(null),merchantId:signal('merchant'),currentStoreId:signal(null),workingContext:signal(null)}}]});
  });
  function editor() {return TestBed.runInInjectionContext(()=>new RoleManagementPage());}
  function invitation() {return TestBed.runInInjectionContext(()=>new StaffInvitationsPage());}
  it('keeps System Roles read-only even when the actor has all role-management permissions', () => {
    const page=editor(); page.openView({...role('system',[P.PRODUCT.CATALOG]),roleScope:'SYSTEM',editable:false,statusEditable:false,status:'ACTIVE',description:'System'} as BusinessRoleDefinition);
    expect(page.canEditForm()).toBe(false); page.save(); page.askStatus(page.selected()!);
    expect(roleApi.update).not.toHaveBeenCalled(); expect(page.statusTarget()).toBeNull();
  });
  it('fails closed when the catalog becomes unavailable after an earlier successful load', () => {
    const page=editor();page.openCreate();page.code.set('TEST_ROLE');page.name.set('Test');page.description.set('Test');page.selectedIds.set([P.PRODUCT.CATALOG]);expect(page.canSave()).toBe(true);
    roleApi.allPermissionOptions.mockReturnValue(throwError(()=>new Error('offline')));page.openCreate();page.code.set('TEST_ROLE');page.name.set('Test');page.description.set('Test');page.selectedIds.set([P.PRODUCT.CATALOG]);page.save();
    expect(page.catalog()).toEqual([]);expect(page.canSave()).toBe(false);expect(roleApi.create).not.toHaveBeenCalled();
  });
  it('rejects inactive or ungrantable definitions in the editor command', () => {
    const page=editor();page.openCreate();page.code.set('TEST_ROLE');page.name.set('Test');page.description.set('Test');page.selectedIds.set([P.PRODUCT.CATALOG]);page.catalog.set([{...permission(P.PRODUCT.CATALOG),grantable:false}]);expect(page.canSave()).toBe(false);
    page.catalog.set([{...permission(P.PRODUCT.CATALOG),status:'INACTIVE'}]);expect(page.canSave()).toBe(false);
    page.catalog.set([{...permission(P.PRODUCT.CATALOG),grantable:undefined}]);expect(page.canSave()).toBe(false);
    page.catalog.set([{...permission(P.PRODUCT.CATALOG),permissionScope:'SYSTEM',grantable:false}]);expect(page.canSave()).toBe(false);
    page.catalog.set([{...permission(P.PRODUCT.CATALOG),delegable:false,grantable:true}]);expect(page.canSave()).toBe(true);
  });
  function fill(page: StaffInvitationsPage) {
    page.firstName.set('A'); page.lastName.set('B'); page.email.set('a@example.test');
    page.workingStart.set('2026-12-18');
  }
  it('submits a single server-authorized Role and work term with an idempotency key', () => {
    const page=invitation(); page.open(); fill(page); page.roleIds.set(['a']);
    expect(page.valid()).toBe(true); page.invite();
    expect(invites.create.mock.calls[0][0]).toMatchObject({roleIds:['a'], workingStart:'2026-12-18', timeZoneId:'Asia/Ho_Chi_Minh'});
    expect(invites.create.mock.calls[0][1]).toMatch(/^[0-9a-f-]{36}$/i);
    expect(page.notice()).toBe('Đã tạo lời mời.');
  });
  it('refuses multiple or injected Roles, and a Store with no authorized candidates', () => {
    const page=invitation(); page.open(); fill(page);
    page.roleIds.set(['a','b']); expect(page.valid()).toBe(false);
    page.roleIds.set(['unknown']); expect(page.valid()).toBe(false);
    page.changeMembershipScope('STORE'); page.changeStores(['foreign']); page.roleIds.set(['a']);
    expect(invites.roleCandidates).toHaveBeenCalledWith('STORE','foreign');
    expect(page.valid()).toBe(false); page.invite(); expect(invites.create).not.toHaveBeenCalled();
  });
});

describe('Multiple Merchant identities', () => {
  let api: any; let auth: AuthService;
  const choices = [{merchantId:'a',membershipId:'ma',displayName:'A',membershipType:'MERCHANT_OWNER'},{merchantId:'b',membershipId:'mb',displayName:'B',membershipType:'MERCHANT_STAFF'}];
  beforeEach(()=>{sessionStorage.removeItem('finpos_workspace:user@example.test');api={get:vi.fn().mockReturnValue(of({hasMerchant:true,merchantData:{email:'user@example.test'},workspaces:choices,activeMerchantId:null}))};TestBed.configureTestingModule({providers:[{provide:ApiService,useValue:api}]});auth=TestBed.inject(AuthService);});
  it('requires an explicit selection and changes the permission-cache identity with Merchant',()=>{
    auth.verifySession().subscribe();expect(auth.activeMerchantId()).toBeNull();expect(auth.sessionIdentity()).toBe('user@example.test');expect(auth.selectMerchant('a')).toBe(true);const a=auth.workspaceContextKey();expect(a).toContain(':merchant:a:');expect(auth.selectMerchant('b')).toBe(true);expect(auth.workspaceContextKey()).toContain(':merchant:b:');expect(auth.workspaceContextKey()).not.toBe(a);expect(auth.selectMerchant('foreign')).toBe(false);expect(auth.activeMerchantId()).toBe('b');
  });
  it('does not trust a selected Merchant absent from authoritative Membership choices',()=>{
    api.get.mockReturnValue(of({hasMerchant:true,merchantData:{email:'user@example.test'},workspaces:choices,activeMerchantId:'foreign'}));auth.verifySession().subscribe();expect(auth.activeMerchantId()).toBeNull();
  });
  it('clears access if onboarding returns a corrupt Membership contract',()=>{
    api.get.mockReturnValue(of({hasMerchant:true,merchantData:{email:'user@example.test'},workspaces:[]}));let failed=false;auth.verifySession().subscribe({error:()=>failed=true});expect(failed).toBe(true);expect(auth.sessionIdentity()).toBe('');expect(auth.merchantChoices()).toEqual([]);
  });
});

describe('Role change refresh and invalidation (authoritative views, no SSE endpoint)', () => {
  let facade: AuthorizationFacade;
  let api: { get: ReturnType<typeof vi.fn> };
  const identity = signal('staff@example.test');
  const snapshot = (actions: string[]) => ({
    merchantId:'merchant', membershipId:'member', membershipType:'MERCHANT_STAFF',
    membershipScope:'MERCHANT', membershipDomain:'MERCHANT', owner:false,
    merchantViewAllowed:true, groupViewAllowed:false, storeId:null, groupId:null, stores:[],
    views: [{id:'ROLES',actions}],
  });
  beforeEach(() => {
    identity.set('staff@example.test');
    api={get:vi.fn().mockReturnValue(of(snapshot([P.AUTHORIZATION.ROLE_DIRECTORY])))};
    TestBed.configureTestingModule({providers:[{provide:ApiService,useValue:api},
      {provide:AuthService,useValue:{sessionIdentity:identity,activeMerchantId:()=> 'merchant',
        workspace:{invalidateRequests:vi.fn(),syncResolvedStore:vi.fn()}}}]});
    facade=TestBed.inject(AuthorizationFacade);
    vi.spyOn(facade.context,'preferredStoreId').mockReturnValue(null);
    facade.ensureLoaded().subscribe();
  });
  it('refreshes committed role revocation without retaining the prior action', () => {
    expect(facade.can(P.AUTHORIZATION.ROLE_DIRECTORY)).toBe(true);
    api.get.mockReturnValue(of(snapshot([])));
    facade.refresh().subscribe();
    expect(facade.can(P.AUTHORIZATION.ROLE_DIRECTORY)).toBe(false);
  });
  it('closes access on identity change or authentication invalidation', () => {
    identity.set('other@example.test'); expect(facade.ready()).toBe(false);
    identity.set('staff@example.test');
    TestBed.inject(AuthorizationInvalidationService).denied.next(401);
    expect(facade.can(P.AUTHORIZATION.ROLE_DIRECTORY)).toBe(false);
  });
});
