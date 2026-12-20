import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { ChangeDetectionStrategy, Component, DestroyRef, effect, inject, signal, untracked } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { TableModule, TableLazyLoadEvent } from 'primeng/table';
import { DialogModule } from 'primeng/dialog';
import { SkeletonModule } from 'primeng/skeleton';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs/operators';
import { Observable, Subscription } from 'rxjs';
import { ReturnCaseResponse, ReturnCaseItemResponse, ItemCondition, FaultAttribution, ReturnDisposition } from '../../../../../../shared/interfaces/sales-return.interface';
import { SalesReturnService } from '../../../../../../core/services/orders/sales-return.service';
import { MoneyAccount, MoneyService } from '../../../../../../core/services/finance/money.service';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { NotificationService } from '../../../../../../core/notifications/notification.service';
import { PrimeTableAdapter } from '../../../../../../shared/utils/prime-table.adapter';
import { SalesReturnModalComponent } from '../../components/sales-return-modal/sales-return-modal.component';

@Component({
  selector: 'app-sales-return-management', standalone: true,
  imports: [CommonModule, FormsModule, TableModule, DialogModule, SkeletonModule, SalesReturnModalComponent],
  templateUrl: './sales-return-management.page.html', changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SalesReturnManagementPage {
  private readonly api = inject(SalesReturnService);
  private readonly money = inject(MoneyService);
  readonly auth = inject(AuthorizationFacade);
  readonly context = inject(StoreContextService);
  private readonly notifications = inject(NotificationService);
  private readonly destroy = inject(DestroyRef);
  readonly returnCases = signal<ReturnCaseResponse[]>([]);
  readonly selectedCase = signal<ReturnCaseResponse | null>(null);
  readonly isLoading = signal(false);
  readonly isDetailLoading = signal(false);
  readonly isActionSubmitting = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly actionError = signal<string | null>(null);
  readonly page = signal(0);
  readonly pageSize = signal(10);
  readonly total = signal(0);
  readonly isCreateModalOpen = signal(false);
  readonly action = signal<'approve' | 'reject' | 'inspect' | 'disburse' | null>(null);
  readonly notes = signal('');
  readonly amount = signal<number | null>(null);
  readonly inspectionItem = signal<ReturnCaseItemResponse | null>(null);
  readonly condition = signal<ItemCondition>('UNKNOWN');
  readonly fault = signal<FaultAttribution>('UNKNOWN');
  readonly disposition = signal<ReturnDisposition>('QUARANTINE');
  readonly evidencePreviews = signal<Record<string, string>>({});
  readonly evidenceLoading = signal(false);
  // Hoàn chuyển khoản thủ công: chọn quỹ BANK/E_WALLET + mã giao dịch ngân hàng làm bằng chứng.
  readonly refundMethod = signal<'CASH' | 'MANUAL_BANK_TRANSFER'>('MANUAL_BANK_TRANSFER');
  readonly refundAccounts = signal<MoneyAccount[]>([]);
  readonly refundMoneyAccountId = signal('');
  readonly refundExternalReference = signal('');
  readonly refundAccountsLoading = signal(false);
  readonly refundAccountsError = signal<string | null>(null);
  private evidenceReads: Subscription[] = [];
  private generation = 0;
  private actionGeneration = 0;
  private readonly uncertain = new Set<string>();

  constructor() {
    this.destroy.onDestroy(() => this.clearEvidence());
    effect(() => {
      const store = this.context.currentStoreId();
      const merchant = this.context.merchantId();
      untracked(() => {
        this.clearEvidence(); this.generation++; this.actionGeneration++; this.page.set(0); this.returnCases.set([]);
        this.total.set(0); this.isDetailLoading.set(false); this.selectedCase.set(null); this.action.set(null);
        this.actionError.set(null); this.isCreateModalOpen.set(false);
        if (store && merchant) this.loadReturnCases(); else this.errorMessage.set('Chọn Store để xem hồ sơ trả hàng.');
      });
    });
  }

  // The Store view projects action IDs after evaluating server canonical permissions.
  canCreate(): boolean {
    return this.auth.canAtStore(PERMISSIONS.ORDER.RETURN_REQUEST, this.context.currentStoreId());
  }
  private scoped(c: ReturnCaseResponse, permission: string): boolean {
    return !!c.merchantId && c.merchantId === this.auth.merchantId() &&
      c.storeId === this.context.currentStoreId() && this.auth.canAtStore(permission, c.storeId);
  }
  canApprove(c: ReturnCaseResponse): boolean {
    return c.refundRequested && c.refundStatus === 'PENDING_APPROVAL' &&
      this.scoped(c, PERMISSIONS.FINANCE.REFUND_APPROVAL);
  }
  canInspect(c: ReturnCaseResponse): boolean {
    return !['COMPLETED', 'REJECTED'].includes(c.returnStatus) && this.scoped(c, PERMISSIONS.ORDER.RETURN_INSPECTION);
  }
  canDisburse(c: ReturnCaseResponse): boolean {
    return ['APPROVED', 'PENDING_DISBURSEMENT'].includes(c.refundStatus) &&
      this.scoped(c, PERMISSIONS.FINANCE.REFUND_DISBURSEMENT);
  }
  private loadRefundAccounts(c: ReturnCaseResponse): void {
    this.refundAccounts.set([]); this.refundMoneyAccountId.set(''); this.refundAccountsError.set(null);
    this.refundAccountsLoading.set(true);
    const gen = this.actionGeneration;
    this.money.listAccounts().pipe(finalize(() => { if (gen === this.actionGeneration) this.refundAccountsLoading.set(false); }), takeUntilDestroyed(this.destroy))
      .subscribe({ next: accounts => {
        if (gen !== this.actionGeneration || this.selectedCase()?.id !== c.id) return;
        const eligible = (accounts ?? []).filter(a => a.merchantId === c.merchantId && a.status === 'ACTIVE' && a.currency === 'VND' &&
          (a.accountType === 'BANK' || a.accountType === 'E_WALLET') && (!a.storeId || a.storeId === c.storeId));
        this.refundAccounts.set(eligible);
        if (eligible.length === 1) this.refundMoneyAccountId.set(eligible[0].id);
        if (!eligible.length) this.refundAccountsError.set('Chưa có quỹ ngân hàng/ví ACTIVE (VND) cho Store này. Tạo quỹ trước khi hoàn chuyển khoản.');
      }, error: () => { if (gen === this.actionGeneration) this.refundAccountsError.set('Không tải được danh sách quỹ. Kiểm tra quyền tài chính rồi thử lại.'); } });
  }
  loadReturnCases(): void {
    const storeId = this.context.currentStoreId();
    if (!storeId) return;
    const gen = ++this.generation;
    this.isLoading.set(true); this.errorMessage.set(null); this.returnCases.set([]);
    this.api.getReturnCases({ storeId, page: this.page(), size: this.pageSize(), sort: 'requestedAt,desc' })
      .pipe(finalize(() => { if (gen === this.generation) this.isLoading.set(false); }), takeUntilDestroyed(this.destroy))
      .subscribe({ next: page => {
        if (gen !== this.generation) return;
        if (page.content.some(c => c.storeId !== storeId || c.merchantId !== this.auth.merchantId())) {
          this.errorMessage.set('Response không đúng phạm vi Merchant/Store. Đã ẩn dữ liệu.'); return;
        }
        this.returnCases.set(page.content); this.total.set(page.totalElements);
      }, error: err => { if (gen === this.generation) { this.total.set(0); this.errorMessage.set(this.errorText(err)); } } });
  }
  onPage(e: TableLazyLoadEvent): void {
    const query = PrimeTableAdapter.toPageQuery(e);
    this.pageSize.set(query.size); this.page.set(query.page); this.loadReturnCases();
  }
  openReview(c: ReturnCaseResponse): void {
    if (this.isActionSubmitting()) return;
    this.clearEvidence();
    const gen = ++this.actionGeneration;
    const store = this.context.currentStoreId(); this.actionError.set(null); this.errorMessage.set(null); this.selectedCase.set(null);
    this.isDetailLoading.set(true);
    this.api.getReturnCaseById(c.id).pipe(finalize(() => { if (gen === this.actionGeneration) this.isDetailLoading.set(false); }), takeUntilDestroyed(this.destroy)).subscribe({
      next: detail => {
        if (gen !== this.actionGeneration || store !== this.context.currentStoreId()) return;
        if (detail.id !== c.id || detail.storeId !== store || detail.merchantId !== this.auth.merchantId()) {
          this.errorMessage.set('Không được truy cập hồ sơ ngoài Merchant/Store.'); return;
        }
        this.selectedCase.set(detail);
        // A read resolves status, never triggers a financial retry automatically.
        if (detail.refundStatus === 'REFUNDED' || detail.refundStatus === 'PENDING_DISBURSEMENT') this.uncertain.delete(detail.id);
      }, error: err => { if (gen === this.actionGeneration) this.errorMessage.set(this.errorText(err)); },
    });
  }
  remainingRefund(c: ReturnCaseResponse): number { return c.remainingRefundAmount ?? Math.max(0, (c.approvedRefundAmount ?? 0) - (c.debtAdjustedAmount ?? 0)); }
  outstandingPayout(c: ReturnCaseResponse): number {
    return c.refundStatus === 'REFUNDED' ? 0 : this.remainingRefund(c);
  }
  hasAllocation(c: ReturnCaseResponse, method: string): boolean {
    return c.refundAllocations?.some(row => row.refundMethod === method && row.amount > 0) ?? false;
  }
  refundChannel(method: string): string {
    return ({ CASH: 'Tiền mặt tại quầy', MANUAL_BANK_TRANSFER: 'Chuyển khoản thủ công', DEBT_ADJUSTMENT: 'Giảm nợ' } as Record<string, string>)[method] ?? 'Kênh chưa xác minh';
  }
  needsBankEvidence(c: ReturnCaseResponse): boolean {
    return this.remainingRefund(c) > 0 && (!c.refundAllocations?.length || this.hasAllocation(c, 'MANUAL_BANK_TRANSFER'));
  }
  authorizedPlan(c: ReturnCaseResponse): boolean {
    const rows = c.refundAllocations;
    if (!rows?.length) return true; // Keep the existing manual transfer / zero legacy path.
    if (rows.some(row => !['CASH', 'MANUAL_BANK_TRANSFER', 'DEBT_ADJUSTMENT'].includes(row.refundMethod) ||
      !Number.isFinite(row.amount) || row.amount < 0 ||
      (row.refundMethod === 'DEBT_ADJUSTMENT' && row.status !== 'SETTLED'))) return false;
    return Math.abs(rows.reduce((sum, row) => sum + row.amount, 0) - c.approvedRefundAmount) < 0.00001 &&
      Math.abs(rows.filter(row => row.refundMethod !== 'DEBT_ADJUSTMENT').reduce((sum, row) => sum + row.amount, 0) - this.remainingRefund(c)) < 0.00001;
  }
  cashPaid(c: ReturnCaseResponse): number {
    if (!c.refundAllocations?.length) return Math.max(0, c.actualRefundedAmount - (c.debtAdjustedAmount ?? 0));
    return c.refundAllocations.filter(row => row.status === 'SETTLED' && row.refundMethod !== 'DEBT_ADJUSTMENT')
      .reduce((sum, row) => sum + row.amount, 0);
  }
  openAction(kind: 'approve' | 'reject' | 'inspect' | 'disburse', item?: ReturnCaseItemResponse): void {
    const c = this.selectedCase();
    if (!c || this.isActionSubmitting()) return;
    if (this.uncertain.has(c.id)) { this.actionError.set('Thao tác trước chưa xác minh. Cần đối chiếu server, không tự gửi lại.'); return; }
    if ((kind === 'approve' || kind === 'reject') && !this.canApprove(c)) return;
    if (kind === 'inspect' && (!this.canInspect(c) || !item || (item.inspection && !item.inspection.preliminary))) return;
    if (kind === 'disburse' && !this.canDisburse(c)) return;
    this.notes.set(''); this.amount.set(kind === 'disburse' ? this.remainingRefund(c) : c.requestedAmount);
    this.inspectionItem.set(item || null); this.condition.set('UNKNOWN'); this.fault.set('UNKNOWN');
    this.disposition.set('QUARANTINE'); this.actionError.set(null); this.action.set(kind);
    if (kind === 'disburse') {
      this.refundMethod.set(this.hasAllocation(c, 'CASH') && !this.needsBankEvidence(c) ? 'CASH' : 'MANUAL_BANK_TRANSFER');
      this.refundExternalReference.set('');
      if (this.needsBankEvidence(c)) this.loadRefundAccounts(c);
    }
  }
  executeAction(): void {
    const c = this.selectedCase(), kind = this.action(), item = this.inspectionItem();
    if (!c || !kind || this.isActionSubmitting()) return;
    if (this.uncertain.has(c.id)) { this.actionError.set('Thao tác trước chưa xác minh. Cần đối chiếu server, không tự gửi lại.'); return; }
    let request: Observable<ReturnCaseResponse>;
    if (kind === 'approve' && this.canApprove(c)) {
      const amount = this.amount();
      if (amount === null || !Number.isFinite(amount) || amount > Number.MAX_SAFE_INTEGER || amount < 0 || amount > c.requestedAmount) {
        this.actionError.set('Số tiền duyệt không hợp lệ hoặc vượt tiền yêu cầu.'); return;
      }
      request = this.api.approveRefund(c.id, { approvedRefundAmount: amount, notes: this.notes() });
    } else if (kind === 'reject' && this.canApprove(c)) {
      if (!this.notes().trim()) { this.actionError.set('Cần lý do từ chối.'); return; }
      request = this.api.rejectRefund(c.id, { rejectionReason: this.notes().trim() });
    } else if (kind === 'inspect' && item && (!item.inspection || item.inspection.preliminary) && this.canInspect(c)) {
      if (this.disposition() === 'RESTOCK' && this.condition() !== 'GOOD') {
        this.actionError.set('Chỉ đề xuất nhập lại hàng còn tốt; máy chủ sẽ kiểm tra chứng từ và chính sách nhập kho.'); return;
      }
      request = this.api.inspectItem(c.id, item.id, { condition: this.condition(), faultType: this.fault(), disposition: this.disposition(), receivedQty: item.requestedQty, notes: this.notes() });
    } else if (kind === 'disburse' && this.canDisburse(c)) {
      if (!this.authorizedPlan(c)) { this.actionError.set('Phân bổ hoàn tiền chưa khớp số tiền được duyệt. Hãy tải lại hồ sơ.'); return; }
      if (this.remainingRefund(c) === 0) {
        // Đã giảm nợ đủ: Backend đóng REFUNDED, không chi tiền/không cần bằng chứng quỹ.
        request = this.api.disburseRefund(c.id, { amount: 0, paymentMethod: 'MANUAL_BANK_TRANSFER', notes: this.notes() });
      } else if (this.refundMethod() === 'CASH') {
        if (!this.hasAllocation(c, 'CASH') || this.needsBankEvidence(c)) { this.actionError.set('Máy chủ chưa xác nhận phân bổ tiền mặt riêng cho hồ sơ này.'); return; }
        request = this.api.disburseRefund(c.id, { amount: this.remainingRefund(c), paymentMethod: 'CASH', notes: this.notes() });
      } else {
        const moneyAccountId = this.refundMoneyAccountId();
        const externalReference = this.refundExternalReference().trim();
        if (!moneyAccountId || !this.refundAccounts().some(a => a.id === moneyAccountId)) { this.actionError.set('Chọn quỹ ngân hàng/ví chi hoàn.'); return; }
        if (!externalReference) { this.actionError.set('Nhập mã giao dịch ngân hàng làm bằng chứng đối soát.'); return; }
        request = this.api.disburseRefund(c.id, { amount: this.remainingRefund(c), paymentMethod: 'MANUAL_BANK_TRANSFER', moneyAccountId, externalReference, notes: this.notes() });
      }
    } else { this.actionError.set('Không đủ quyền hoặc trạng thái đã thay đổi.'); return; }
    const gen = this.actionGeneration; const store = this.context.currentStoreId();
    const bankReference = this.refundExternalReference().trim();
    this.isActionSubmitting.set(true); this.actionError.set(null);
    request.pipe(finalize(() => this.isActionSubmitting.set(false)), takeUntilDestroyed(this.destroy)).subscribe({
      next: response => {
        if (gen !== this.actionGeneration || store !== this.context.currentStoreId()) return;
        if (response.id !== c.id || response.storeId !== c.storeId || response.merchantId !== c.merchantId) {
          this.uncertain.add(c.id); this.actionError.set('Response không khớp hồ sơ; dừng thao tác và kiểm tra lại.'); return;
        }
        const confirmed = kind === 'approve' ? response.refundStatus === 'APPROVED' :
          kind === 'reject' ? response.refundStatus === 'REJECTED' :
          kind === 'inspect' ? response.items.some(line => line.id === item?.id && line.inspection && !line.inspection.preliminary) : response.refundStatus === 'REFUNDED' && !!response.disbursedBy && !!response.disbursedAt && (c.refundAllocations?.length
          ? c.refundAllocations.every(expected => response.refundAllocations?.some(actual =>
              actual.sequenceNo === expected.sequenceNo && actual.refundMethod === expected.refundMethod &&
              actual.amount === expected.amount && actual.status === 'SETTLED' &&
              (actual.refundMethod !== 'CASH' || !!actual.refundTransactionId && !!actual.shiftId) &&
              (actual.refundMethod !== 'MANUAL_BANK_TRANSFER' || actual.externalReference === bankReference && !!actual.moneyAccountId)))
          : this.remainingRefund(c) === 0 ? (response.debtAdjustedAmount ?? 0) >= c.approvedRefundAmount
            : response.refundMethod === 'MANUAL_BANK_TRANSFER' && response.refundExternalReference === bankReference);
        if (kind === 'disburse' && response.refundStatus === 'PENDING_DISBURSEMENT') {
          this.action.set(null); this.selectedCase.set(response); this.actionError.set('Chưa chi tiền: quỹ có chứng cứ không đủ. Hồ sơ vẫn được duyệt; cần bổ sung và xác nhận quỹ.'); this.loadReturnCases(); return;
        }
        if (!confirmed) {
          this.uncertain.add(c.id); this.actionError.set('HTTP thành công nhưng chưa xác nhận được kết quả nghiệp vụ. Cần đối chiếu server.'); return;
        }
        this.action.set(null); this.selectedCase.set(response); this.loadReturnCases();
        this.notifications.success('Server đã cập nhật hồ sơ. Kiểm tra trạng thái và số tiền thực chi bên dưới.');
        // Re-read canonical state after command; never fabricate APPROVED / REFUNDED locally.
        this.isActionSubmitting.set(false);
        this.openReview(response);
      },
      error: err => {
        if (gen !== this.actionGeneration) return;
        if (!err?.status || err.status >= 500) this.uncertain.add(c.id);
        this.actionError.set(this.errorText(err) + ' Không tự gửi lại thao tác tài chính; tải lại hồ sơ để đối chiếu.');
      },
    });
  }
  closeDetail(): void { if (!this.isActionSubmitting()) { this.clearEvidence(); this.action.set(null); this.selectedCase.set(null); this.actionGeneration++; } }
  onCreated(): void { this.loadReturnCases(); }
  loadEvidence(evidenceId: string): void {
    const c = this.selectedCase(); if (!c || !c.evidences?.some(e => e.id === evidenceId) || this.evidenceLoading()) return;
    const gen = this.actionGeneration; this.evidenceLoading.set(true); this.actionError.set(null);
    this.evidenceReads.push(this.api.evidenceContent(c.id, evidenceId).pipe(finalize(() => { if (gen === this.actionGeneration) this.evidenceLoading.set(false); }), takeUntilDestroyed(this.destroy)).subscribe({
      next: blob => {
        if (gen !== this.actionGeneration || this.selectedCase()?.id !== c.id || this.context.currentStoreId() !== c.storeId) return;
        if (!['image/png', 'image/jpeg'].includes(blob.type)) { this.actionError.set('Nội dung chứng cứ không phải ảnh hợp lệ.'); return; }
        const old = this.evidencePreviews()[evidenceId]; if (old) URL.revokeObjectURL(old);
        this.evidencePreviews.update(urls => ({...urls, [evidenceId]: URL.createObjectURL(blob)}));
      }, error: () => this.actionError.set('Không tải được ảnh. Kiểm tra quyền và Store hiện tại, sau đó thử lại.'),
    }));
  }
  private clearEvidence(): void {
    this.evidenceReads.forEach(s => s.unsubscribe()); this.evidenceReads = [];
    Object.values(this.evidencePreviews()).forEach(url => URL.revokeObjectURL(url));
    this.evidencePreviews.set({}); this.evidenceLoading.set(false);
  }
  evidenceUrl(url?: string | null): string | null {
    if (!url) return null;
    try { const parsed = new URL(url); return parsed.protocol === 'https:' ? parsed.href : null; } catch { return null; }
  }
  private errorText(err: { status?: number; error?: {message?: string} }): string {
    if(err?.error?.message==='PRODUCT_RESTOCK_POLICY_UNVERIFIED') return 'Chưa có chính sách tái bán Product được phê duyệt; không thể nhập hàng lại tồn bán được.';
    if(err?.error?.message==='LOT_RESTOCK_REQUIRES_VERIFIED_STOCK_RETURN_RECEIPT') return 'Trả hàng theo lô đang chờ chứng từ Stock được xác minh; chưa được nhập lại tồn bán được.';
    if(err?.error?.message==='CASH_SHIFT_NOT_READY') return 'Chức năng quỹ chưa được mở trên môi trường này. Không thực hiện chi tiền.';
    switch (err?.status) {
      case 401: return 'Phiên đăng nhập hết hạn. Hãy đăng nhập lại.';
      case 403: return 'Không có quyền thực hiện tại Store này.';
      case 404: return 'Không tìm thấy hồ sơ hoặc endpoint chưa triển khai.';
      case 409: return 'Dữ liệu đã thay đổi hoặc thao tác trùng. Hãy tải lại.';
      case 400: case 422: return 'Backend từ chối dữ liệu/trạng thái nghiệp vụ. Kiểm tra hồ sơ và số lượng.';
      default: return 'Chưa xác minh được kết quả từ server.';
    }
  }
}
