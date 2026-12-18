import { Injectable, Signal, computed, inject, signal } from '@angular/core';
import { StoreContextService } from '../services/merchants/store-context.service';
import { ScopeMode } from '../../shared/interfaces/scope-mode.interface';
import { AuthorizationPolicy } from './authorization.model';

/** Lý do guard chặn route, truyền sang màn hình trạng thái trống qua queryParams. */
export type AuthzDenyReason = 'UNRESOLVED' | 'WRONG_CONTEXT' | 'MISSING_PERMISSION';

/**
 * Nguồn tín hiệu quyền do AuthorizationFacade đăng ký khi khởi tạo.
 * Service không inject facade để tránh vòng phụ thuộc DI
 * (facade -> AuthzContextService -> StoreContextService).
 */
export interface AuthzSource {
  ready: Signal<boolean>;
  /** Mã quyền legacy từ view actions đã được backend kiểm chứng. */
  codes: Signal<ReadonlySet<string>>;
  viewIds: Signal<readonly string[]>;
  viewActions: Signal<Readonly<Record<string, readonly string[]>>>;
  owner: Signal<boolean>;
  groupViewAllowed: Signal<boolean>;
  merchantViewAllowed: Signal<boolean>;
}

const EMPTY_SET: ReadonlySet<string> = new Set<string>();

/**
 * WC-04: một nguồn sự thật hiển thị quyền cho Sidebar, Route Guard và
 * has-permission directive. Đọc WorkingContext (backend) qua
 * StoreContextService; backend vẫn là nơi enforce thật.
 */
@Injectable({ providedIn: 'root' })
export class AuthzContextService {
  private readonly store = inject(StoreContextService);
  private readonly source = signal<AuthzSource | null>(null);

  /** AuthorizationFacade gọi một lần trong constructor. */
  bind(source: AuthzSource): void {
    this.source.set(source);
  }

  readonly ready = computed(() => this.source()?.ready() ?? false);

  readonly contextType = computed<ScopeMode>(() => this.store.contextType());

  /**
   * Tập mã quyền hiệu lực: hợp mã legacy (view actions) với
   * WorkingContext.permissions đã expand MANAGE gồm READ ở backend.
   * So sánh exact match như EffectivePermissions phía BE.
   */
  readonly permissions = computed<ReadonlySet<string>>(() => {
    if (!this.ready()) return EMPTY_SET;
    const codes = new Set<string>(this.source()?.codes() ?? EMPTY_SET);
    for (const code of this.store.workingContext()?.permissions ?? []) codes.add(code);
    return codes;
  });

  /** Đang ở đúng cấp yêu cầu; không yêu cầu cấp thì chỉ cần đã xác định ngữ cảnh. */
  hasContext(allowed?: ScopeMode | readonly ScopeMode[]): boolean {
    const current = this.contextType();
    if (current === 'UNRESOLVED') return false;
    if (!allowed || (Array.isArray(allowed) && allowed.length === 0)) return true;
    return Array.isArray(allowed) ? allowed.includes(current) : allowed === current;
  }

  /** Permission rỗng/undefined: chỉ cần đúng contextType. UNRESOLVED luôn fail-closed. */
  can(permission?: string | null, requiredContext?: ScopeMode | readonly ScopeMode[]): boolean {
    if (!this.ready() || !this.hasContext(requiredContext)) return false;
    if (!permission) return true;
    return this.permissions().has(permission);
  }

  canAll(permissions: readonly string[], requiredContext?: ScopeMode | readonly ScopeMode[]): boolean {
    if (!this.ready() || !this.hasContext(requiredContext)) return false;
    const codes = this.permissions();
    return permissions.every((code) => codes.has(code));
  }

  canAny(permissions: readonly string[], requiredContext?: ScopeMode | readonly ScopeMode[]): boolean {
    if (!this.ready() || !this.hasContext(requiredContext)) return false;
    if (permissions.length === 0) return true;
    const codes = this.permissions();
    return permissions.some((code) => codes.has(code));
  }

  hasView(viewId: string): boolean {
    return this.ready() && (this.source()?.viewIds() ?? []).includes(viewId);
  }

  canViewAction(viewId: string, action: string): boolean {
    return this.ready() && (this.source()?.viewActions()?.[viewId] ?? []).includes(action);
  }

  /**
   * Đánh giá policy menu/route. Mục còn khai báo view/viewAction
   * (chưa migrate) lọc thêm lớp projection cũ; mục không khai báo
   * chỉ lọc qua contextType + permissions. Giữ nguyên ngữ nghĩa cũ
   * của AuthorizationFacade.canAccess.
   */
  canAccess(policy: AuthorizationPolicy): boolean {
    return this.denyReason(policy) === null;
  }

  denyReason(policy: AuthorizationPolicy): AuthzDenyReason | null {
    if (!policy || policy.unsupported) {
      return this.contextType() === 'UNRESOLVED' ? 'UNRESOLVED' : 'MISSING_PERMISSION';
    }
    if (!this.ready() || this.contextType() === 'UNRESOLVED') return 'UNRESOLVED';

    const contextType = this.contextType();
    if (policy.contexts && !policy.contexts.includes(contextType)) return 'WRONG_CONTEXT';
    if (contextType === 'GROUP' && !(this.source()?.groupViewAllowed() ?? false)) return 'WRONG_CONTEXT';
    if (contextType === 'MERCHANT' && !(this.source()?.merchantViewAllowed() ?? false)) return 'WRONG_CONTEXT';
    if (contextType === 'STORE' && !this.store.currentStoreId()) return 'WRONG_CONTEXT';

    if (policy.ownerOnly && !(this.source()?.owner() ?? false)) return 'MISSING_PERMISSION';
    // Tương thích tạm: managementOnly chờ migrate sang permission tường minh.
    if (policy.managementOnly) return 'MISSING_PERMISSION';

    if (policy.view) {
      if (!this.hasView(policy.view)) return 'MISSING_PERMISSION';
      return !policy.viewAction || this.canViewAction(policy.view, policy.viewAction)
        ? null
        : 'MISSING_PERMISSION';
    }

    const codes = this.permissions();
    const anyOfAllowed = !policy.anyOf?.length || policy.anyOf.some((code) => codes.has(code));
    const allOfAllowed = !policy.allOf?.length || policy.allOf.every((code) => codes.has(code));
    return anyOfAllowed && allOfAllowed ? null : 'MISSING_PERMISSION';
  }
}
