import { Injectable, signal } from '@angular/core';
import { Subject } from 'rxjs';

export type MembershipDomain = 'GROUP' | 'MERCHANT' | 'STORE' | 'SYSTEM';

export interface WorkspaceSelection {
  merchantId: string;
  membershipId: string;
  membershipDomain: MembershipDomain | null;
  storeId: string | null;
}

@Injectable({ providedIn: 'root' })
export class WorkspaceRequestContext {
  readonly merchantId = signal<string | null>(null);
  readonly membershipDomain = signal<MembershipDomain | null>(null);
  readonly membershipId = signal<string | null>(null);
  readonly storeId = signal<string | null>(null);
  // WC-03: ngữ cảnh stateless theo tab gửi qua X-Context-Type/Id.
  readonly contextType = signal<string | null>(null);
  readonly contextId = signal<string | null>(null);
  readonly changed = new Subject<void>();

  setContext(type: string | null, id: string | null): void {
    this.contextType.set(type && id ? type : null);
    this.contextId.set(type && id ? id : null);
  }

  invalidateRequests(): void {
    this.changed.next();
  }

  /** Chọn đầy đủ ngữ cảnh Workspace đã được Backend xác minh; hủy request cũ khi ngữ cảnh thay đổi. */
  selectWorkspace(selection: WorkspaceSelection | null): void {
    const nextMerchantId = selection?.merchantId ?? null;
    const nextDomain = selection?.membershipDomain ?? null;
    const nextMembershipId = selection?.membershipId ?? null;
    const nextStoreId = selection?.storeId ?? null;
    const unchanged =
      this.merchantId() === nextMerchantId &&
      this.membershipDomain() === nextDomain &&
      this.membershipId() === nextMembershipId &&
      this.storeId() === nextStoreId;
    if (unchanged) return;
    this.invalidateRequests();
    this.merchantId.set(nextMerchantId);
    this.membershipDomain.set(nextDomain);
    this.membershipId.set(nextMembershipId);
    this.storeId.set(nextStoreId);
    if (!selection) this.setContext(null, null);
  }

  /** Giữ tương thích với các caller chỉ truyền merchantId; xóa domain/membership/store cũ khi đổi Merchant. */
  selectMerchant(id: string | null): void {
    if (this.merchantId() === id && id !== null) return;
    if (
      this.merchantId() === null &&
      id === null &&
      this.membershipDomain() === null &&
      this.membershipId() === null &&
      this.storeId() === null
    ) {
      return;
    }
    this.invalidateRequests();
    this.merchantId.set(id);
    this.membershipDomain.set(null);
    this.membershipId.set(null);
    this.storeId.set(null);
  }

  /** Chuyển cửa hàng chủ động trong cùng Workspace; hủy các request nghiệp vụ đang chạy của cửa hàng cũ. */
  selectStore(storeId: string | null): void {
    if (this.storeId() === storeId) return;
    this.invalidateRequests();
    this.storeId.set(storeId);
  }

  /** Đồng bộ Store ID đã được Backend xác minh khi khởi tạo hoặc đặt lại mà không hủy luồng tải hiện hành. */
  syncResolvedStore(storeId: string | null): void {
    if (this.storeId() === storeId) return;
    this.storeId.set(storeId);
  }
}
