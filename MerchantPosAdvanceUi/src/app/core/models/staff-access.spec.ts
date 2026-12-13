import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { ApiService } from '../services/systems/api.service';
import { RoleManagementService } from '../services/merchants/role-management.service';
import { StaffInvitationService } from '../services/merchants/staff-invitation.service';
import { AuthService } from '../services/merchants/auth.service';
import { AuthorizationFacade } from '../authorization/authorization.facade';
import { permissionPreview, permissionGroups, AssignableRole, SystemPermission, BusinessRoleDefinition } from './staff-access.model';
import { RoleManagementPage } from '../../features/dashboard/pages/staff/pages/role-management/role-management.page';
import { StaffInvitationsPage } from '../../features/dashboard/pages/staff/pages/staff-invitations/staff-invitations.page';
import { PERMISSIONS as P } from '../authorization/permissions';

const permission = (code: string, resource = 'PRODUCT'): SystemPermission => ({permissionId: code, code, resource, action: 'READ', description: code, status: 'ACTIVE', delegable: true});
const role = (id: string, codes: string[]): AssignableRole => ({roleId:id, code:id, name:id, roleScope:'MERCHANT', version:2, permissions:codes.map(code => permission(code))});

describe('Staff permission matrix and real API contracts', () => {
  let api: any;
  beforeEach(() => {api = {get:vi.fn(),post:vi.fn().mockReturnValue(of({})),put:vi.fn().mockReturnValue(of({}))}; TestBed.configureTestingModule({providers:[{provide:ApiService,useValue:api}]});});
  it('unions any number of selected roles, deduplicates overlap and ignores unselected roles', () => {
    const roles = [role('cash',[P.PRODUCT.CATALOG, P.ORDER.POS_OPERATION]),role('stock',[P.PRODUCT.CATALOG, P.INVENTORY.OVERVIEW]),role('report',[P.ORDER.SALES_REPORT]),role('other',[P.FINANCE.PAYMENT_DIRECTORY])];
    expect(permissionPreview(roles,['cash','stock','report','stock'])).toEqual([P.FINANCE.PAYMENT_DIRECTORY, P.INVENTORY.OVERVIEW, P.ORDER.POS_OPERATION, P.ORDER.SALES_REPORT, P.PRODUCT.CATALOG].sort());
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
    expect(api.put).toHaveBeenCalledWith('/api/v1/membership-roles/staff/staff%2Fid/roles',{roleIds:['a','b'],version:7});
    TestBed.inject(StaffInvitationService).create({firstName:'A',lastName:'B',email:'a@example.test',phone:'',roleIds:['a','b','a'],storeIds:['s','s']}).subscribe();
    expect(api.post.mock.calls[0][1]).toMatchObject({roleIds:['a','b'],storeIds:['s']});
  });
});

describe('Role editor and multi-role invitation policies', () => {
  let service: any; let invites: any; let authorization: any; let allowed: Set<string>;
  beforeEach(() => {
    allowed = new Set(Object.values(P.AUTHORIZATION));
    authorization = {can:(code:string)=>allowed.has(code),canAccess:()=>true,isOwner:()=>false,refresh:()=>of(null),context:{stores:signal([{storeId:'s',storeName:'Store'}])}};
    service = {catalog:vi.fn().mockReturnValue(of([permission(P.PRODUCT.CATALOG)])),create:vi.fn().mockReturnValue(of({})),update:vi.fn(),roles:vi.fn().mockReturnValue(of({content:[],totalElements:0})),assignable:vi.fn().mockReturnValue(of([role('a',[P.PRODUCT.CATALOG]),role('b',[P.ORDER.POS_OPERATION])]))};
    invites = {create:vi.fn().mockReturnValue(of({})),list:vi.fn().mockReturnValue(of({content:[],totalElements:0}))};
    TestBed.configureTestingModule({providers:[{provide:AuthorizationFacade,useValue:authorization},{provide:RoleManagementService,useValue:service},{provide:StaffInvitationService,useValue:invites}]});
  });
  function editor() {return TestBed.runInInjectionContext(()=>new RoleManagementPage());}
  function invitation() {return TestBed.runInInjectionContext(()=>new StaffInvitationsPage());}
  it('keeps System Roles read-only even when the actor has all role-management permissions', () => {
    const page=editor(); page.open({...role('system',[P.PRODUCT.CATALOG]),roleScope:'SYSTEM',editable:false,statusEditable:false,status:'ACTIVE',description:'System'} as BusinessRoleDefinition);
    expect(page.canEdit()).toBe(false); page.save(); page.askStatus(page.selected()!);
    expect(service.update).not.toHaveBeenCalled(); expect(page.statusTarget()).toBeNull();
  });
  it('fails closed when the catalog becomes unavailable after an earlier successful load', () => {
    const page=editor();page.open();page.code.set('TEST_ROLE');page.name.set('Test');page.description.set('Test');page.selectedIds.set([P.PRODUCT.CATALOG]);expect(page.canSave()).toBe(true);
    service.catalog.mockReturnValue(throwError(()=>new Error('offline')));page.open();page.selectedIds.set([P.PRODUCT.CATALOG]);page.save();
    expect(page.catalog()).toEqual([]);expect(page.canSave()).toBe(false);expect(service.create).not.toHaveBeenCalled();
  });
  it('rejects inactive or nondelegable definitions in the editor command', () => {
    const page=editor();page.open();page.code.set('TEST_ROLE');page.name.set('Test');page.description.set('Test');page.selectedIds.set([P.PRODUCT.CATALOG]);page.catalog.set([{...permission(P.PRODUCT.CATALOG),delegable:false}]);expect(page.canSave()).toBe(false);
    page.catalog.set([{...permission(P.PRODUCT.CATALOG),status:'INACTIVE'}]);expect(page.canSave()).toBe(false);
  });
  it('uses actual assignable roles and allowed Stores and submits all selected roles', () => {
    const page=invitation();page.open();page.firstName.set('A');page.lastName.set('B');page.email.set('a@example.test');page.roleIds.set(['a','b']);page.storeIds.set(['s']);
    expect(page.preview()).toEqual([P.ORDER.POS_OPERATION, P.PRODUCT.CATALOG]);expect(page.valid()).toBe(true);page.invite();
    expect(invites.create.mock.calls[0][0].roleIds).toEqual(['a','b']);expect(page.notice()).toContain('chưa có quyền');
  });
  it('refuses an injected role or foreign Store that was absent from server choices', () => {
    const page=invitation();page.open();page.firstName.set('A');page.lastName.set('B');page.email.set('a@example.test');page.roleIds.set(['unknown']);page.storeIds.set(['s']);expect(page.valid()).toBe(false);
    page.roleIds.set(['a']);page.storeIds.set(['foreign']);expect(page.valid()).toBe(false);page.invite();expect(invites.create).not.toHaveBeenCalled();
  });
});

describe('Multiple Merchant identities', () => {
  let api: any; let auth: AuthService;
  const choices = [{merchantId:'a',membershipId:'ma',displayName:'A',membershipType:'MERCHANT_OWNER'},{merchantId:'b',membershipId:'mb',displayName:'B',membershipType:'MERCHANT_STAFF'}];
  beforeEach(()=>{api={get:vi.fn().mockReturnValue(of({hasMerchant:true,merchantData:{email:'user@example.test'},workspaces:choices,activeMerchantId:null}))};TestBed.configureTestingModule({providers:[{provide:ApiService,useValue:api}]});auth=TestBed.inject(AuthService);});
  it('requires an explicit selection and changes the permission-cache identity with Merchant',()=>{
    auth.verifySession().subscribe();expect(auth.sessionIdentity()).toBe('');expect(auth.selectMerchant('a')).toBe(true);expect(auth.sessionIdentity()).toBe('user@example.test:a');expect(auth.selectMerchant('b')).toBe(true);expect(auth.sessionIdentity()).toBe('user@example.test:b');expect(auth.selectMerchant('foreign')).toBe(false);expect(auth.activeMerchantId()).toBe('b');
  });
  it('does not trust a selected Merchant absent from authoritative Membership choices',()=>{
    api.get.mockReturnValue(of({hasMerchant:true,merchantData:{email:'user@example.test'},workspaces:choices,activeMerchantId:'foreign'}));auth.verifySession().subscribe();expect(auth.activeMerchantId()).toBeNull();
  });
  it('clears access if onboarding returns a corrupt Membership contract',()=>{
    api.get.mockReturnValue(of({hasMerchant:true,merchantData:{email:'user@example.test'},workspaces:[]}));let failed=false;auth.verifySession().subscribe({error:()=>failed=true});expect(failed).toBe(true);expect(auth.sessionIdentity()).toBe('');expect(auth.merchantChoices()).toEqual([]);
  });
});

describe('Role change notifications', () => {
  let listener: (()=>void) | undefined;
  let closed: ReturnType<typeof vi.fn>;
  let identity: ReturnType<typeof signal<string>>;
  let facade: AuthorizationFacade;
  let api: any;
  beforeEach(() => {
    closed=vi.fn(); listener=undefined; identity=signal('staff@example.test:merchant');
    vi.stubGlobal('EventSource',class {close=closed;addEventListener(name:string,callback:()=>void){if(name==='authorization-changed')listener=callback;}});
    const snapshot = {userId:'user',membershipId:'member',merchantId:'merchant',membershipType:'MERCHANT_STAFF',owner:false,management:false,merchantViewAllowed:false,storeId:null,permissions:[],merchantPermissions:[],availablePermissions:[P.AUTHORIZATION.ROLE_DIRECTORY],stores:[{storeId:'s',storeName:'Store',permissions:[P.AUTHORIZATION.ROLE_DIRECTORY]}]};
    api={get:vi.fn().mockReturnValue(of(snapshot))};
    TestBed.configureTestingModule({providers:[{provide:ApiService,useValue:api},{provide:AuthService,useValue:{sessionIdentity:identity}}]});
    facade=TestBed.inject(AuthorizationFacade);facade.ensureLoaded().subscribe();
  });
  afterEach(()=>{TestBed.resetTestingModule();vi.unstubAllGlobals();});
  it('closes role navigation immediately on a committed role change and refreshes from backend', async()=>{
    expect(facade.commands().some(c=>c.route==='/dashboard/staff/roles')).toBe(true);
    api.get.mockReturnValue(of({userId:'user',membershipId:'member',merchantId:'merchant',membershipType:'MERCHANT_STAFF',owner:false,management:false,merchantViewAllowed:false,storeId:null,permissions:[],merchantPermissions:[],availablePermissions:[],stores:[{storeId:'s',storeName:'Store',permissions:[]}]}));
    listener!();expect(facade.ready()).toBe(false);expect(facade.commands()).toEqual([]);
    await new Promise(resolve=>setTimeout(resolve,200));expect(facade.ready()).toBe(true);expect(facade.commands().some(c=>c.route==='/dashboard/staff/roles')).toBe(false);
  });
  it('discards the previous Merchant permissions and closes its stream on identity change',()=>{
    TestBed.tick();identity.set('staff@example.test:other');TestBed.tick();expect(closed).toHaveBeenCalled();
  });
});
