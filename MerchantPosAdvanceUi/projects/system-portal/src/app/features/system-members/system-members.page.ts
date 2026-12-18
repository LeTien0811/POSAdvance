import { HttpClient, HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { Component, DestroyRef, Injectable, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Observable, finalize, switchMap, map } from 'rxjs';
import { environment } from '../../core/environment';
import { SystemSessionService } from '../../core/system-session.service';

export interface SystemMember {
  readonly id: string;
  readonly keycloakUserId: string;
  readonly membershipType: string;
  readonly status: string;
  readonly revision: number;
  readonly createdAt: string;
}
interface AdminContext {
  readonly membershipId: string;
  readonly membershipScope: string;
  readonly membershipType: string;
}
interface AvailableContexts {
  readonly contexts: readonly AdminContext[];
}
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const MEMBER_TYPES = ['SYSTEM_OPERATOR', 'SYSTEM_MANAGER', 'SYSTEM_AUDITOR', 'SYSTEM_ADMIN'] as const;
type MemberType = typeof MEMBER_TYPES[number];
type Operation = 'create' | 'status' | 'assign' | 'revoke';

/** No browser bootstrap or token storage: use the existing guarded Admin API. */
@Injectable({providedIn: 'root'})
export class SystemMembersApi {
  private readonly http = inject(HttpClient);
  private readonly url = environment.backendUrl + '/api/v1/admin/platform/system-memberships';

  context(): Observable<string> {
    return this.http.get<AvailableContexts>(environment.backendUrl + '/api/v1/admin/available-contexts')
      .pipe(map(result => {
        const contexts = Array.isArray(result?.contexts)
          ? result.contexts.filter(c => c?.membershipScope === 'SYSTEM' && UUID.test(c.membershipId))
          : [];
        if (contexts.length !== 1) throw new Error('Không xác minh được một System context hợp lệ.');
        return contexts[0].membershipId;
      }));
  }

  private headers(actor: string): HttpHeaders {
    return new HttpHeaders({'X-Admin-Scope': 'SYSTEM', 'X-System-Membership-Id': actor});
  }
  list(actor: string): Observable<readonly SystemMember[]> {
    return this.http.get<readonly SystemMember[]>(this.url, {headers: this.headers(actor)}).pipe(
      map(rows => {
        if (!Array.isArray(rows) || rows.some(r => !r || !UUID.test(r.id)
          || typeof r.keycloakUserId !== 'string' || typeof r.revision !== 'number'
          || typeof r.status !== 'string' || typeof r.membershipType !== 'string')) {
          throw new Error('Backend trả danh sách membership không đúng hợp đồng.');
        }
        return rows;
      }),
    );
  }
  create(actor: string, keycloakUserId: string, membershipType: MemberType): Observable<SystemMember> {
    return this.http.post<SystemMember>(this.url, {keycloakUserId, membershipType}, {headers: this.headers(actor)});
  }
  status(actor: string, member: SystemMember, status: string, reason: string): Observable<SystemMember> {
    return this.http.patch<SystemMember>(this.url + '/' + encodeURIComponent(member.id) + '/status',
      {status, expectedRevision: member.revision, reason}, {headers: this.headers(actor)});
  }
  role(actor: string, member: SystemMember, roleCode: string, reason: string, revoke: boolean): Observable<void> {
    const url = this.url + '/' + encodeURIComponent(member.id) + '/roles';
    const body = {roleCode, reason};
    const headers = this.headers(actor);
    return revoke ? this.http.delete<void>(url, {headers, body}) : this.http.post<void>(url, body, {headers});
  }
}

@Component({
  selector: 'app-system-members-page',
  standalone: true,
  imports: [FormsModule],
  template: `
    <header class="heading">
      <div><p class="eyebrow">QUẢN TRỊ HỆ THỐNG / NHÂN SỰ</p>
        <h1>Nhân viên hệ thống</h1>
        <p class="muted">Quản lý membership và vai trò của danh tính Keycloak đã được cấp hợp lệ.</p>
      </div>
      @if (canAccess()) {
        <div class="actions">
          <button class="btn-md btn-secondary" type="button" (click)="load()" [disabled]="loading() || busy()">Làm mới</button>
          <button class="btn-md btn-primary" type="button" (click)="open('create')" [disabled]="!actor() || loading() || busy()">Thêm nhân viên</button>
        </div>
      }
    </header>
    <details class="surface guide">
      <summary>Hướng dẫn khởi tạo và cấp quyền nhân viên hệ thống</summary>
      <ol>
        <li>Admin đầu tiên phải được khởi tạo bằng CLI bootstrap có phê duyệt và xác minh Keycloak, ngoài System Portal.</li>
        <li>Tạo danh tính thử nghiệm trong realm đã cấu hình, xác minh email và cấp realm role phù hợp qua quy trình IAM được phê duyệt. Không cấp quyền realm-admin cho tài khoản thử nghiệm.</li>
        <li>Đăng nhập bằng System Admin đã có membership; nhập UUID của danh tính mục tiêu để tạo membership. Tạo membership không tự gán System Role.</li>
        <li>Gán vai trò hệ thống hợp lệ bằng thao tác riêng, có lý do. Kiểm tra đăng nhập và quyền thực tế trong phiên riêng của nhân viên.</li>
      </ol>
      <p class="muted">Trang này không tạo mật khẩu, không tạo Keycloak user và không mở lại slot bootstrap đã đóng.</p>
    </details>
    @if (!canAccess()) {
      <div class="surface notice" role="status">Backend chưa cấp View/Action quản lý System Membership. Không thể thực hiện thao tác tại đây.</div>
    } @else {
      @if (error()) { <div class="surface error" role="alert">{{ error() }}</div> }
      @if (notice()) { <div class="surface notice" role="status">{{ notice() }}</div> }
      @if (operation(); as op) {
        <section class="surface editor" aria-labelledby="editor-title">
          <div class="heading">
            <div><h2 id="editor-title">{{ operationTitle() }}</h2>
              @if (selected(); as member) { <p class="muted">Danh tính: {{ member.keycloakUserId }}</p> }
            </div>
            <button type="button" class="btn-sm btn-secondary" (click)="close()" [disabled]="busy()">Đóng</button>
          </div>
          <form (ngSubmit)="submit()">
            @if (op === 'create') {
              <label for="kc-user">Keycloak User ID (UUID)</label>
              <input id="kc-user" name="keycloakUserId" [(ngModel)]="keycloakUserId" required autocomplete="off" placeholder="UUID của danh tính đã tạo">
              <label for="member-type">Loại membership</label>
              <select id="member-type" name="membershipType" [(ngModel)]="membershipType">
                @for (type of memberTypes; track type) { <option [value]="type">{{ type }}</option> }
              </select>
              <p class="muted">Không tự gán vai trò hay quyền. Backend kiểm tra việc cấp membership.</p>
            } @else {
              @if (op === 'status') {
                <p>Trạng thái mới: <strong>{{ nextStatus() }}</strong></p>
              } @else {
                <label for="role-code">Mã System Role đang có trong catalogue</label>
                <input id="role-code" name="roleCode" [(ngModel)]="roleCode" required autocomplete="off">
                <p class="muted">Chỉ nhập mã đã được xác minh trong catalogue thực tế. API hiện chưa trả danh sách vai trò gắn với từng membership.</p>
              }
              <label for="reason">Lý do thực hiện</label>
              <textarea id="reason" name="reason" [(ngModel)]="reason" required rows="3"></textarea>
            }
            <div class="actions">
              <button class="btn-md btn-secondary" type="button" (click)="close()" [disabled]="busy()">Hủy</button>
              <button class="btn-md btn-primary" type="submit" [disabled]="busy() || loading() || !actor()">{{ busy() ? 'Đang xử lý…' : 'Xác nhận' }}</button>
            </div>
          </form>
        </section>
      }
      <section class="surface">
        <div class="heading table-heading"><div><h2>Danh sách membership</h2>
          <p class="muted">{{ loading() ? 'Đang tải từ Backend' : (loaded() ? rows().length + ' bản ghi' : 'Chưa xác minh dữ liệu') }}</p></div>
          <input aria-label="Tìm kiếm membership" placeholder="Tìm theo danh tính, loại, trạng thái" [ngModel]="search()" (ngModelChange)="search.set($event)">
        </div>
        @if (loading()) {
          <p class="muted" role="status">Đang tải…</p>
        } @else if (loaded() && !filtered().length) {
          <p class="muted" role="status">Không có membership phù hợp.</p>
        } @else if (loaded()) {
          <div class="scroll"><table>
            <thead><tr><th>Danh tính Keycloak</th><th>Loại membership</th><th>Trạng thái</th><th>Thao tác</th></tr></thead>
            <tbody>
              @for (member of filtered(); track member.id) {
                <tr>
                  <td><span class="subject">{{ member.keycloakUserId }}</span>
                    @if (member.id === actor()) { <small class="muted">Tài khoản hiện tại</small> }
                  </td>
                  <td>{{ member.membershipType }}</td>
                  <td><span class="state" [class.active]="member.status === 'ACTIVE'">{{ member.status }}</span></td>
                  <td><div class="actions">
                    <button class="btn-sm btn-secondary" type="button" (click)="open('status', member)" [disabled]="busy() || member.id === actor()">{{ member.status === 'ACTIVE' ? 'Ngưng hoạt động' : 'Kích hoạt' }}</button>
                    @if (canManageRoles()) {
                      <button class="btn-sm btn-secondary" type="button" (click)="open('assign', member)" [disabled]="busy() || member.id === actor() || member.status !== 'ACTIVE'">Gán vai trò</button>
                      <button class="btn-sm btn-secondary" type="button" (click)="open('revoke', member)" [disabled]="busy() || member.id === actor()">Thu hồi vai trò</button>
                    }
                  </div></td>
                </tr>
              }
            </tbody>
          </table></div>
        }
      </section>
    }
  `,
  styles: [`
    :host { display:block; color:var(--text-primary,var(--color-text-primary)); }
    h1,h2,p { margin:0; } h1 { font-size:1.65rem; } h2 { font-size:1.05rem; }
    .heading { display:flex; justify-content:space-between; align-items:flex-start; gap:1rem; flex-wrap:wrap; }
    .eyebrow { font-size:.72rem; letter-spacing:.08em; font-weight:600; color:var(--text-muted,var(--color-text-secondary)); margin-bottom:.5rem; }
    .muted { color:var(--text-muted,var(--color-text-secondary)); font-size:.85rem; line-height:1.5; margin-top:.35rem; }
    .surface { margin-top:1rem; border:1px solid var(--border-subtle,var(--color-border-subtle)); background:var(--surface-card,var(--color-surface)); border-radius:.75rem; padding:1.2rem; }
    .guide summary { cursor:pointer; font-weight:600; } .guide li { margin:.55rem 0; line-height:1.5; }
    .actions { display:flex; gap:.5rem; flex-wrap:wrap; align-items:center; }
    .editor form { display:grid; gap:.65rem; max-width:40rem; margin-top:1rem; }
    .editor label { font-weight:600; font-size:.85rem; }
    input,select,textarea { border:1px solid var(--border-default,var(--color-border-subtle)); border-radius:.4rem; padding:.65rem .75rem; color:inherit; background:var(--surface-ground,var(--color-canvas)); font:inherit; min-width:0; }
    .table-heading input { width:min(100%,23rem); } .scroll { overflow:auto; margin-top:1rem; }
    table { width:100%; border-collapse:collapse; text-align:left; font-size:.875rem; }
    th,td { padding:.8rem .65rem; border-bottom:1px solid var(--border-subtle,var(--color-border-subtle)); vertical-align:middle; }
    th { color:var(--text-muted,var(--color-text-secondary)); font-size:.78rem; }
    .subject { display:block; font-family:var(--font-mono,monospace); overflow-wrap:anywhere; }
    .state { font-weight:600; } .state.active { color:var(--color-brand-primary); }
    .error { border-left:3px solid var(--color-danger,#b42318); } .notice { border-left:3px solid var(--color-brand-primary); }
    button:disabled { opacity:.55; cursor:not-allowed; }
    @media(max-width:700px){ .surface { padding:.85rem; } th,td { min-width:8rem; } }
  `],
})
export class SystemMembersPageComponent {
  private readonly api = inject(SystemMembersApi);
  private readonly session = inject(SystemSessionService);
  private readonly destroyRef = inject(DestroyRef);
  readonly memberTypes = MEMBER_TYPES;
  readonly actor = signal('');
  readonly rows = signal<readonly SystemMember[]>([]);
  readonly loading = signal(false);
  readonly loaded = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly notice = signal('');
  readonly search = signal('');
  readonly operation = signal<Operation | null>(null);
  readonly selected = signal<SystemMember | null>(null);
  readonly canAccess = computed(() => this.session.views().some(v => v.id === 'SYSTEM_MEMBERS' && v.actions.includes('ACCESS_MANAGE')));
  readonly canManageRoles = computed(() => this.canAccess() && this.session.views().some(v => v.id === 'SYSTEM_ROLES' && v.actions.includes('MANAGE')));
  readonly filtered = computed(() => {
    const q = this.search().trim().toLowerCase();
    return this.rows().filter(r => [r.keycloakUserId,r.membershipType,r.status].some(v => v.toLowerCase().includes(q)));
  });
  readonly operationTitle = computed(() => ({create:'Thêm membership',status:'Đổi trạng thái',assign:'Gán vai trò',revoke:'Thu hồi vai trò'})[this.operation() ?? 'create']);
  readonly nextStatus = computed(() => this.selected()?.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE');
  keycloakUserId = '';
  membershipType: MemberType = 'SYSTEM_OPERATOR';
  roleCode = '';
  reason = '';

  constructor() { this.load(); }

  load(): void {
    if (!this.canAccess() || this.loading() || this.busy()) return;
    this.loading.set(true); this.loaded.set(false); this.error.set(''); this.actor.set(''); this.rows.set([]);
    this.close();
    this.api.context().pipe(switchMap(actor => {
      this.actor.set(actor); return this.api.list(actor);
    }), takeUntilDestroyed(this.destroyRef), finalize(() => this.loading.set(false))).subscribe({
      next: rows => { this.rows.set(rows); this.loaded.set(true); },
      error: e => { this.actor.set(''); this.error.set(this.describeError(e)); },
    });
  }

  open(op: Operation, member?: SystemMember): void {
    if (!this.canAccess() || !this.actor() || this.busy() || this.loading()) return;
    if (op !== 'create' && (!member || member.id === this.actor())) return;
    if ((op === 'assign' || op === 'revoke') && !this.canManageRoles()) return;
    if (op === 'assign' && member?.status !== 'ACTIVE') return;
    this.selected.set(member ?? null); this.operation.set(op);
    this.keycloakUserId = ''; this.membershipType = 'SYSTEM_OPERATOR'; this.roleCode = ''; this.reason = '';
    this.error.set(''); this.notice.set('');
  }

  close(): void {
    if (!this.busy()) { this.operation.set(null); this.selected.set(null); }
  }

  submit(): void {
    const op = this.operation(); const actor = this.actor(); const member = this.selected();
    if (!op || !actor || !this.canAccess() || this.busy() || this.loading()) return;
    let request: Observable<unknown>;
    if (op === 'create') {
      if (!UUID.test(this.keycloakUserId.trim()) || !MEMBER_TYPES.includes(this.membershipType)) {
        this.error.set('Nhập UUID hợp lệ và chọn loại membership.'); return;
      }
      request = this.api.create(actor,this.keycloakUserId.trim(),this.membershipType);
    } else {
      if (!member || member.id === actor || !this.reason.trim()) {
        this.error.set('Cần danh tính khác tài khoản hiện tại và lý do hợp lệ.'); return;
      }
      if (op === 'status') {
        if (!['ACTIVE','INACTIVE'].includes(member.status)) { this.error.set('Trạng thái không được hỗ trợ.'); return; }
        request = this.api.status(actor,member,this.nextStatus(),this.reason.trim());
      } else {
        if (!this.canManageRoles() || (op === 'assign' && member.status !== 'ACTIVE')) return;
        if (!/^[A-Z][A-Z0-9_]{2,63}$/.test(this.roleCode.trim())) {
          this.error.set('Mã vai trò không hợp lệ.'); return;
        }
        request = this.api.role(actor,member,this.roleCode.trim(),this.reason.trim(),op === 'revoke');
      }
    }
    this.busy.set(true); this.error.set(''); this.notice.set('');
    request.pipe(takeUntilDestroyed(this.destroyRef),finalize(() => this.busy.set(false))).subscribe({
      next: () => {
        this.busy.set(false); this.close();
        this.notice.set(op === 'create' ? 'Đã tạo membership. Cần gán vai trò riêng nếu được phép.' : 'Backend đã xác nhận thao tác.');
        this.load();
      },
      error: e => { this.error.set(this.describeError(e)); },
    });
  }

  private describeError(e: unknown): string {
    if (e instanceof HttpErrorResponse) {
      if (e.status === 403) return 'Không đủ quyền hoặc System context không còn hợp lệ (403).';
      if (e.status === 401) return 'Phiên đăng nhập hết hạn (401).';
      if (e.status === 409) return 'Xung đột trạng thái hoặc revision (409). Kiểm tra dữ liệu và tải lại trước khi thử lại.';
      if (e.status === 400) return 'Backend từ chối dữ liệu nhập (400).';
      if (e.status === 0) return 'Không kết nối được Backend.';
      return 'Backend trả lỗi (' + e.status + '). Kiểm tra nhật ký vận hành.';
    }
    return e instanceof Error ? e.message : 'Không xác minh được dữ liệu.';
  }
}
