import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { SystemMembersApi } from './system-members.api';
import { environment } from '../../core/environment';

describe('SystemMembersApi', () => {
  const actor = '00000000-0000-4000-8000-000000000001';
  const target = '00000000-0000-4000-8000-000000000002';
  const base = environment.backendUrl + '/api/v1/admin/platform/system-memberships';
  let api: SystemMembersApi;
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({providers:[provideHttpClient(),provideHttpClientTesting()]});
    api = TestBed.inject(SystemMembersApi);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('uses only an actual SYSTEM context and rejects an ambiguous context', () => {
    let actual = '';
    api.context().subscribe(v => actual = v);
    http.expectOne(environment.backendUrl + '/api/v1/admin/available-contexts').flush({
      contexts:[{membershipId:actor,membershipScope:'SYSTEM'}, {membershipId:target,membershipScope:'MERCHANT'}],
    });
    expect(actual).toBe(actor);
    let rejected = false;
    api.context().subscribe({error:() => rejected = true});
    http.expectOne(environment.backendUrl + '/api/v1/admin/available-contexts').flush({
      contexts:[{membershipId:actor,membershipScope:'SYSTEM'}, {membershipId:target,membershipScope:'SYSTEM'}],
    });
    expect(rejected).toBe(true);
  });
  it('sends actor headers and no automatic role grant on create', () => {
    api.create(actor,target,'SYSTEM_OPERATOR').subscribe();
    const req = http.expectOne(base);
    expect(req.request.method).toBe('POST');
    expect(req.request.headers.get('X-Admin-Scope')).toBe('SYSTEM');
    expect(req.request.headers.get('X-System-Membership-Id')).toBe(actor);
    expect(req.request.body).toEqual({keycloakUserId:target,membershipType:'SYSTEM_OPERATOR'});
    req.flush({});
  });
  it('uses expected revision for status and explicit body for revoke', () => {
    const member = {id:target,keycloakUserId:target,membershipType:'SYSTEM_OPERATOR',status:'ACTIVE',revision:3,createdAt:''};
    api.status(actor,member,'INACTIVE','test').subscribe();
    const req = http.expectOne(base + '/' + target + '/status');
    expect(req.request.method).toBe('PATCH');
    expect(req.request.body).toEqual({status:'INACTIVE',expectedRevision:3,reason:'test'});
    req.flush(member);
    api.role(actor,member,'revoke','SYSTEM_OPERATOR','test').subscribe();
    const revoke = http.expectOne(base + '/' + target + '/roles/revoke');
    expect(revoke.request.method).toBe('POST');
    expect(revoke.request.body).toEqual({roleCode:'SYSTEM_OPERATOR',reason:'test'});
    revoke.flush(null);
  });
});
