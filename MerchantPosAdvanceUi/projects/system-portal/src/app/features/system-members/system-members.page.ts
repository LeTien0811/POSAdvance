import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Observable, finalize, switchMap } from 'rxjs';
import { SystemSessionService } from '../../core/system-session.service';
import {
  MEMBER_TYPES,
  MemberOperation,
  MemberType,
  SystemMember,
  SystemMembersApi,
  UUID_PATTERN,
} from './system-members.api';

/**
 * Logic view trang Nhân viên hệ thống: trạng thái, điều kiện hiển thị và
 * xử lý thao tác. HTML ở system-members.page.html, CSS ở
 * system-members.page.css, gọi API ở system-members.api.ts.
 */
@Component({
  selector: 'app-system-members-page',
  standalone: true,
  imports: [FormsModule],
  templateUrl: './system-members.page.html',
  styleUrls: ['./system-members.page.css'],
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
  readonly operation = signal<MemberOperation | null>(null);
  readonly selected = signal<SystemMember | null>(null);
  readonly canAccess = computed(() => this.session.views().some(v => v.id === 'SYSTEM_MEMBERS' && v.actions.includes('ACCESS_MANAGE')));
  readonly canManageRoles = computed(() => this.canAccess() && this.session.views().some(v => v.id === 'SYSTEM_ROLES' && v.actions.includes('MANAGE')));
  readonly filtered = computed(() => {
    const q = this.search().trim().toLowerCase();
    return this.rows().filter(r => [r.keycloakUserId, r.membershipType, r.status].some(v => v.toLowerCase().includes(q)));
  });
  readonly operationTitle = computed(() => ({ create: 'Thêm membership', status: 'Đổi trạng thái', assign: 'Gán vai trò', revoke: 'Thu hồi vai trò' })[this.operation() ?? 'create']);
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

  open(op: MemberOperation, member?: SystemMember): void {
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
      if (!UUID_PATTERN.test(this.keycloakUserId.trim()) || !MEMBER_TYPES.includes(this.membershipType)) {
        this.error.set('Nhập UUID hợp lệ và chọn loại membership.'); return;
      }
      request = this.api.create(actor, this.keycloakUserId.trim(), this.membershipType);
    } else {
      if (!member || member.id === actor || !this.reason.trim()) {
        this.error.set('Cần danh tính khác tài khoản hiện tại và lý do hợp lệ.'); return;
      }
      if (op === 'status') {
        if (!['ACTIVE', 'INACTIVE'].includes(member.status)) { this.error.set('Trạng thái không được hỗ trợ.'); return; }
        request = this.api.status(actor, member, this.nextStatus(), this.reason.trim());
      } else {
        if (!this.canManageRoles() || (op === 'assign' && member.status !== 'ACTIVE')) return;
        if (!/^[A-Z][A-Z0-9_]{2,63}$/.test(this.roleCode.trim())) {
          this.error.set('Mã vai trò không hợp lệ.'); return;
        }
        request = this.api.role(actor, member, op, this.roleCode.trim(), this.reason.trim());
      }
    }
    this.busy.set(true); this.error.set(''); this.notice.set('');
    request.pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.busy.set(false))).subscribe({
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
