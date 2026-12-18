import { ScopeMode } from './../../../shared/interfaces/scope-mode.interface';
import { Injectable, computed, inject, signal, Optional } from '@angular/core';
import { AuthService } from './auth.service';
import { Observable, of } from 'rxjs';
import { WorkspaceAuthorization, WorkingContext } from '../../authorization/authorization.model';
import { StoreResponse } from './store-management.service';
export const STORE_STORAGE_KEY = 'finpos_current_store_id';
export const MERCHANT_SCOPE_STORAGE_VALUE = 'ALL';
export const GROUP_SCOPE_STORAGE_VALUE = 'GROUP';

@Injectable({ providedIn: 'root' })
export class StoreContextService {
  private readonly auth = inject(AuthService);
  private readonly choices = signal<StoreResponse[]>([]);
  private readonly active = signal<StoreResponse | null>(null);
  readonly merchantId = signal<string | null>(null);
  readonly merchantViewAllowed = signal(false);
  readonly groupViewAllowed = signal(false);
  readonly scopeMode = signal<ScopeMode>('UNRESOLVED');
  // WC-03: WorkingContext backend là nguồn sự thật ngữ cảnh.
  readonly workingContext = signal<WorkingContext | null>(null);
  readonly groupId = signal<string | null>(null);
  readonly errorMessage = signal<string | null>(null);
  readonly isLoading = signal(false);
  readonly stores = this.choices.asReadonly();
  readonly selectedStore = this.active.asReadonly();
  readonly currentStoreId = computed(() => this.active()?.storeId ?? null);
  readonly isStoreSelected = computed(() => !!this.currentStoreId());
  readonly isMerchantScope = computed(() => this.scopeMode() === 'MERCHANT');
  readonly isGroupScope = computed(() => this.scopeMode() === 'GROUP');
  // WC-02: merchant đang chọn chỉ có nghĩa ngoài cấp GROUP; lên GROUP xóa sạch.
  readonly activeMerchantId = computed(() =>
    this.scopeMode() === 'GROUP' ? null : this.merchantId());

  readonly contextType = this.scopeMode.asReadonly();

  readonly isMember = computed(() => !this.merchantViewAllowed());
  readonly canSwitchStore = computed(() => this.merchantViewAllowed() || this.stores().length > 0);
  readonly currentStoreName = computed(
    () =>
      this.active()?.storeName ?? (this.isMerchantScope() ? 'Toàn bộ Merchant' : 'Chọn cửa hàng'),
  );
  readonly scopeNotice = computed(() =>
    this.active()
      ? `Đang truy vấn theo cửa hàng: ${this.currentStoreName()}`
      : this.isMerchantScope()
        ? 'Đang truy vấn toàn bộ Merchant theo quyền được cấp.'
        : 'Chọn cửa hàng được phân công để tiếp tục.',
  );

  persistSelectedStore(storeId: string | null): void {
    this.save(storeId ? storeId : MERCHANT_SCOPE_STORAGE_VALUE);
  }

  getScope(
    membersScope: string,
    merchantViewAllowed: boolean,
    groupViewAllowed: boolean,
  ): ScopeMode {
    if (!['GROUP', 'MERCHANT', 'STORE'].includes(membersScope)) {
      return 'UNRESOLVED';
    }
    if (this.active() !== null) {
      return this.merchantId() ? 'STORE' : 'UNRESOLVED';
    }
    if (membersScope === 'GROUP') {
      if (this.merchantId() && merchantViewAllowed) {
        return 'MERCHANT';
      }
      return groupViewAllowed ? 'GROUP' : 'UNRESOLVED';
    }
    if (membersScope === 'MERCHANT') {
      return merchantViewAllowed && this.merchantId() ? 'MERCHANT' : 'UNRESOLVED';
    }
    return 'UNRESOLVED';
  }

  applyAuthorization(context: WorkspaceAuthorization): void {
    this.workingContext.set(context.workingContext ?? null);
    this.groupId.set(context.workingContext?.groupId ?? context.groupId ?? null);
    this.merchantId.set(context.merchantId);
    this.merchantViewAllowed.set(context.merchantViewAllowed);
    this.groupViewAllowed.set(context.groupViewAllowed);
    this.choices.set(
      context.stores.map((s) => ({
        storeId: s.storeId,
        storeName: s.storeName,
        storeAddress: '',
        storePhone: '',
        storeType: '',
        status: 'ACTIVE',
      })),
    );
    const active = context.stores.find((s) => s.storeId === context.storeId);
    this.active.set(active ? this.choices().find((s) => s.storeId === active.storeId)! : null);
    // WC-02: F5 giữ cấp GROUP đã chọn theo tab, chỉ khi actor thật sự có
    // quyền Group; lựa chọn cũ của tài khoản khác bị bỏ qua.
    if (this.savedScope() === GROUP_SCOPE_STORAGE_VALUE
        && context.membershipScope === 'GROUP' && context.groupViewAllowed) {
      this.active.set(null);
      this.scopeMode.set('GROUP');
      this.syncRequestContext('GROUP', this.groupId());
      return;
    }
    // WC-03: ưu tiên contextType backend trả về, chỉ suy từ cờ view khi
    // backend cũ chưa có workingContext.
    const wcType = context.workingContext?.contextType;
    const mode: ScopeMode = wcType === 'GROUP' || wcType === 'MERCHANT' || wcType === 'STORE'
      ? wcType
      : this.getScope(context.membershipScope, context.merchantViewAllowed, context.groupViewAllowed);
    this.scopeMode.set(mode);
    this.syncRequestContext(mode, this.contextIdFor(mode, context));
  }

  /** WC-03: cấp workspace đã lưu theo tab để nạp header trước ensureLoaded khi F5. */
  savedScopeKind(): 'GROUP' | 'MERCHANT' | 'STORE' | null {
    const value = this.savedScope();
    if (value === GROUP_SCOPE_STORAGE_VALUE) return 'GROUP';
    if (value === MERCHANT_SCOPE_STORAGE_VALUE) return 'MERCHANT';
    return value ? 'STORE' : null;
  }
  preferredStoreId(): string | null {
    const value = this.savedScope();
    return value && value !== 'ALL' && value !== GROUP_SCOPE_STORAGE_VALUE ? value : null;
  }
  // WC-02: sessionStorage theo tab, localStorage chỉ fallback tab mới.
  private savedScope(): string | null {
    try {
      return sessionStorage.getItem(this.storageKey())
        ?? localStorage.getItem(this.storageKey());
    } catch {
      return null;
    }
  }
  setCurrentStore(store: StoreResponse | string | null | undefined): boolean {
    if (!store || store === 'ALL' || store === 'MERCHANT') return this.selectMerchantScope();
    const id = typeof store === 'string' ? store : store.storeId;
    const found = this.stores().find((s) => s.storeId === id);
    if (!found) return false;
    if (this.currentStoreId() !== id) {
      if (this.auth.workspace?.selectStore) {
        this.auth.workspace.selectStore(id);
      } else {
        this.auth.workspace.invalidateRequests();
      }
    }
    this.scopeMode.set('STORE');
    this.active.set(found);
    this.syncRequestContext('STORE', id);
    this.save(id);
    return true;
  }
  selectMerchantScope(): boolean {
    if (!this.merchantViewAllowed()) return false;
    if (this.currentStoreId()) {
      if (this.auth.workspace?.selectStore) {
        this.auth.workspace.selectStore(null);
      } else {
        this.auth.workspace.invalidateRequests();
      }
    }
    this.active.set(null);
    this.scopeMode.set('MERCHANT');
    this.syncRequestContext('MERCHANT', this.merchantId());
    this.save('ALL');
    return true;
  }
  clearStoreSelection() {
    return this.selectMerchantScope();
  }
  // WC-02: đối xứng setCurrentStore/selectMerchantScope cho cấp GROUP.
  selectGroupScope(): boolean {
    if (!this.groupViewAllowed()) return false;
    this.auth.workspace.invalidateRequests();
    this.active.set(null);
    this.scopeMode.set('GROUP');
    this.syncRequestContext('GROUP', this.groupId());
    this.save(GROUP_SCOPE_STORAGE_VALUE);
    return true;
  }

  reset(clearRequestStore = true): void {
    this.clearSavedScope();
    this.workingContext.set(null);
    this.groupId.set(null);
    this.syncRequestContext(null, null);
    this.active.set(null);
    this.choices.set([]);
    this.merchantId.set(null);
    this.merchantViewAllowed.set(false);
    this.groupViewAllowed.set(false);
    this.scopeMode.set('UNRESOLVED');
    if (clearRequestStore) this.auth.workspace?.syncResolvedStore?.(null);
  }
  // Kept for existing read-only consumers; authoritative loading belongs to AuthorizationFacade.
  loadStores(): Observable<StoreResponse[]> {
    return of(this.stores());
  }
  initStoreContext(): void {
    this.errorMessage.set('Dùng nút tải lại quyền để cập nhật cửa hàng.');
  }
  private contextIdFor(mode: ScopeMode, context: WorkspaceAuthorization): string | null {
    if (mode === 'GROUP') return this.groupId();
    if (mode === 'MERCHANT') return context.workingContext?.merchantId ?? context.merchantId ?? null;
    if (mode === 'STORE') return context.workingContext?.storeId ?? context.storeId ?? null;
    return null;
  }
  private syncRequestContext(type: string | null, id: string | null): void {
    this.auth.workspace?.setContext?.(type, id);
    // WC-03 F5: lưu cặp type/id vào sessionStorage theo tab để nạp lại
    // header trước request đầu tiên, không phụ thuộc biến RAM service.
    try {
      if (type && id) sessionStorage.setItem(`${this.storageKey()}:context`, `${type}:${id}`);
      else sessionStorage.removeItem(`${this.storageKey()}:context`);
    } catch { /* storage bị chặn thì bỏ qua */ }
  }
  /** Tab hiện tại đã có lựa chọn workspace trong sessionStorage chưa (không tính localStorage fallback). */
  hasSavedContextInTab(): boolean {
    try {
      return sessionStorage.getItem(this.storageKey()) !== null
        || sessionStorage.getItem(`${this.storageKey()}:context`) !== null;
    } catch { return false; }
  }
  /** Cặp ngữ cảnh đã lưu theo tab, đọc từ sessionStorage khi F5. */
  savedContext(): { type: string; id: string } | null {
    try {
      const raw = sessionStorage.getItem(`${this.storageKey()}:context`);
      const sep = raw?.indexOf(':') ?? -1;
      if (!raw || sep <= 0) return null;
      return { type: raw.slice(0, sep), id: raw.slice(sep + 1) };
    } catch { return null; }
  }
  private storageKey() {
    const contextKey = this.auth.workspaceContextKey?.() || this.auth.sessionIdentity();
    return `${STORE_STORAGE_KEY}:${contextKey}`;
  }
  private save(value: string) {
    try {
      sessionStorage.setItem(this.storageKey(), value);
      localStorage.setItem(this.storageKey(), value);
    } catch {
      this.errorMessage.set('Không thể lưu lựa chọn cửa hàng trong trình duyệt.');
    }
  }
  // WC-02: xóa lựa chọn workspace khi đăng xuất, tránh tài khoản sau thừa hưởng.
  clearSavedScope(): void {
    try {
      sessionStorage.removeItem(this.storageKey());
      sessionStorage.removeItem(`${this.storageKey()}:context`);
      localStorage.removeItem(this.storageKey());
    } catch { /* trình duyệt chặn storage thì bỏ qua */ }
  }
}
