import { ScopeMode } from './../../../shared/interfaces/scope-mode.interface';
import { Injectable, computed, inject, signal, Optional } from '@angular/core';
import { AuthService } from './auth.service';
import { Observable, of } from 'rxjs';
import { WorkspaceAuthorization } from '../../authorization/authorization.model';
import { StoreResponse } from './store-management.service';
export const STORE_STORAGE_KEY = 'finpos_current_store_id';
export const MERCHANT_SCOPE_STORAGE_VALUE = 'ALL';

@Injectable({ providedIn: 'root' })
export class StoreContextService {
  private readonly auth = inject(AuthService);
  private readonly choices = signal<StoreResponse[]>([]);
  private readonly active = signal<StoreResponse | null>(null);
  readonly merchantId = signal<string | null>(null);
  readonly merchantViewAllowed = signal(false);
  readonly businessViewAllowed = signal(false);
  readonly scopeMode = signal<ScopeMode>('UNRESOLVED');
  readonly errorMessage = signal<string | null>(null);
  readonly isLoading = signal(false);
  readonly stores = this.choices.asReadonly();
  readonly selectedStore = this.active.asReadonly();
  readonly currentStoreId = computed(() => this.active()?.storeId ?? null);
  readonly isStoreSelected = computed(() => !!this.currentStoreId());
  readonly isMerchantScope = computed(() => this.scopeMode() === 'MERCHANT');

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

  getScope(
    membersScope: string,
    merchantViewAllowed: boolean,
    businessViewAllowed: boolean,
  ): ScopeMode {
    // businessViewAllowed và merchantViewAllowed không loại trừ nhau:
    // Group Owner chọn Merchant có cả hai cờ, vẫn là MERCHANT presentation.
    // Phạm vi trình bày suy từ context tổ chức đã chọn (membershipScope +
    // merchantId/store đã chọn), cờ view chỉ xác minh quyền truy cập.
    if (!['GROUP', 'BUSINESS', 'MERCHANT', 'STORE'].includes(membersScope)) {
      return 'UNRESOLVED';
    }
    if (this.active() !== null) {
      return this.merchantId() ? 'STORE' : 'UNRESOLVED';
    }
    if (membersScope === 'GROUP' || membersScope === 'BUSINESS') {
      // Đã chọn Merchant hợp lệ trong Group/Business context.
      if (this.merchantId() && merchantViewAllowed && membersScope === 'GROUP') {
        return 'MERCHANT';
      }
      // Pure Group: không cần Merchant ID giả, chỉ cần Group access đã xác minh.
      return businessViewAllowed ? 'BUSINESS' : 'UNRESOLVED';
    }
    if (membersScope === 'MERCHANT') {
      return merchantViewAllowed && this.merchantId() ? 'MERCHANT' : 'UNRESOLVED';
    }
    // STORE chưa chọn Store: không suy diễn quyền Merchant.
    return 'UNRESOLVED';
  }

  applyAuthorization(context: WorkspaceAuthorization): void {
    this.merchantId.set(context.merchantId);
    this.merchantViewAllowed.set(context.merchantViewAllowed);
    this.businessViewAllowed.set(context.businessViewAllowed);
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
    this.scopeMode.set(
      this.getScope(
        context.membershipScope,
        context.merchantViewAllowed,
        context.businessViewAllowed,
      ),
    );
  }

  preferredStoreId(): string | null {
    try {
      const value = localStorage.getItem(this.storageKey());
      return value && value !== 'ALL' ? value : null;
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
    this.save('ALL');
    return true;
  }
  clearStoreSelection() {
    return this.selectMerchantScope();
  }

  reset(clearRequestStore = true): void {
    this.active.set(null);
    this.choices.set([]);
    this.merchantId.set(null);
    this.merchantViewAllowed.set(false);
    this.businessViewAllowed.set(false);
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
  private storageKey() {
    const contextKey = this.auth.workspaceContextKey?.() || this.auth.sessionIdentity();
    return `${STORE_STORAGE_KEY}:${contextKey}`;
  }
  private save(value: string) {
    try {
      localStorage.setItem(this.storageKey(), value);
    } catch {
      this.errorMessage.set('Không thể lưu lựa chọn cửa hàng trong trình duyệt.');
    }
  }
}
