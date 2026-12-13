import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { DialogModule } from 'primeng/dialog';
import { TableModule } from 'primeng/table';
import { ButtonModule } from 'primeng/button';
import { TagModule } from 'primeng/tag';
import { SkeletonModule } from 'primeng/skeleton';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subject, takeUntil } from 'rxjs';
import { finalize } from 'rxjs/operators';
import { ReturnIntakeCoordinator } from '../../../../../../core/services/orders/return-intake-coordinator';
import {
  ClientReturnItemDraft,
  CreateReturnCaseRequest,
  FaultAttribution,
  ItemCondition,
  PhotoEvidenceItem,
  ReturnCaseResponse,
  ReturnDisposition,
} from '../../../../../../shared/interfaces/sales-return.interface';
import { SalesReturnService } from '../../../../../../core/services/orders/sales-return.service';
import { OrderResponse } from '../../../../../../shared/interfaces/order.interface';
import { NotificationService } from '../../../../../../core/notifications/notification.service';
import { NGXLogger } from '../../../../../../core/services/systems/logger.service';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';

@Component({
  selector: 'app-sales-return-modal',
  providers: [ReturnIntakeCoordinator],
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    DialogModule,
    TableModule,
    ButtonModule,
    TagModule,
    SkeletonModule,
  ],
  templateUrl: './sales-return-modal.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SalesReturnModalComponent {
  readonly auth = inject(AuthorizationFacade);
  private readonly intake = inject(ReturnIntakeCoordinator);
  readonly detailsIncomplete = signal(false);
  private scopeGeneration = 0;
  private readonly scopeStop = new Subject<void>();
  private detailsActive = false;
  readonly submissionUncertain = signal(false);
  readonly draftWarning = "Tình trạng và ảnh sẽ được lưu sau khi server tạo hồ sơ. Đây là kiểm tra sơ bộ, không phải duyệt hoàn tiền hay quyết định nhập kho. Số lượng còn được trả do server xác minh.";
  private readonly returnService = inject(SalesReturnService);
  private readonly storeContextService = inject(StoreContextService);
  private readonly notificationService = inject(NotificationService);
  private readonly logger = inject(NGXLogger);
  private readonly destroyRef = inject(DestroyRef);

  // Inputs & Outputs
  readonly isOpen = input<boolean>(false);
  readonly initialOrderCode = input<string | null>(null);
  readonly close = output<void>();
  readonly returnCompleted = output<ReturnCaseResponse>();

  // Wizard state: 1 (Lookup), 2 (Inspection Draft), 3 (Disposition Proposal), 4 (Refund Decision), 5 (Server Response Summary)
  readonly step = signal<number>(1);
  readonly isSearching = signal<boolean>(false);
  readonly isSubmitting = signal<boolean>(false);
  readonly errorMessage = signal<string | null>(null);

  // Step 1: Lookup
  readonly searchInput = signal<string>('');
  readonly matchedOrder = signal<OrderResponse | null>(null);

  // Step 2 & 3: Inspection Draft Items
  readonly returnItems = signal<ClientReturnItemDraft[]>([]);
  readonly returnReason = signal<string>('Khách hàng yêu cầu đổi trả sản phẩm');
  readonly customerReportedAt = signal<string>(new Date(Date.now() - new Date().getTimezoneOffset() * 60000).toISOString().substring(0, 16));

  // Step 4: Refund Decision
  readonly refundRequested = signal<boolean>(true);
  readonly refundReason = signal<string>('Khách muốn trả hàng và hoàn tiền mặt');
  readonly refundMethod = signal<'CASH'>('CASH');

  // Step 5: Authoritative Server Response
  readonly createdReturnCase = signal<ReturnCaseResponse | null>(null);

  // Computed: Tổng số lượng các món đã chọn trả
  readonly totalReturnQuantity = computed(() => {
    return this.returnItems().reduce((sum, item) => sum + item.quantity, 0);
  });

  // Kiểm tra có ít nhất 1 mặt hàng với số lượng > 0
  readonly hasSelectedItems = computed(() => {
    return this.returnItems().some((item) => item.quantity > 0);
  });

  // Invariant Check: Có món hàng MOLDY bị chọn RESTOCK hay không
  readonly hasMoldyRestockViolation = computed(() => {
    return this.returnItems().some(
      (item) =>
        item.quantity > 0 &&
        item.condition === 'MOLDY' &&
        item.proposedDisposition === 'RESTOCK',
    );
  });

  constructor() {
    this.destroyRef.onDestroy(() => this.revokePhotoUrls());
    effect(() => {
      const open = this.isOpen();
      const store = this.storeContextService.currentStoreId();
      const code = this.initialOrderCode();

      if (open) {
        untracked(() => {
          this.resetWizard();
          if (code) {
            this.searchInput.set(code);
            this.lookupOrder();
          }
        });
      }
    });
  }

  resetWizard(): void {
    const pending = this.createdReturnCase();
    if (pending && this.detailsIncomplete() && pending.storeId === this.storeContextService.currentStoreId()) { this.step.set(5); return; }
    this.scopeGeneration++; this.scopeStop.next(); this.detailsActive = false; this.isSubmitting.set(false); this.detailsIncomplete.set(false);
    this.step.set(1);
    this.errorMessage.set(null);
    this.revokePhotoUrls();
    this.matchedOrder.set(null);
    this.returnItems.set([]);
    this.createdReturnCase.set(null);
    this.returnReason.set('Khách hàng yêu cầu đổi trả sản phẩm');
    this.refundRequested.set(true);
    this.refundReason.set('Khách muốn trả hàng và hoàn tiền mặt');
    this.refundMethod.set('CASH');
    this.customerReportedAt.set(new Date(Date.now() - new Date().getTimezoneOffset() * 60000).toISOString().substring(0, 16));
  }

  lookupOrder(): void {
    const query = this.searchInput().trim();
    if (this.isSearching() || this.isSubmitting() || this.createdReturnCase() || this.submissionUncertain()) return;
    if (!query) {
      this.errorMessage.set('Vui lòng nhập mã đơn hàng hoặc mã UUID.');
      return;
    }

    this.isSearching.set(true);
    this.errorMessage.set(null);

    this.returnService
      .lookupOrder(query, this.storeContextService.currentStoreId())
      .pipe(
        finalize(() => this.isSearching.set(false)),
        takeUntil(this.scopeStop), takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (order) => {
          if (!order) {
            this.errorMessage.set('Không tìm thấy đơn hàng phù hợp.');
            return;
          }
          if (order.status !== 'PAID' && order.status !== 'COMPLETED') {
            this.errorMessage.set(
              `Chỉ được phép thực hiện đổi trả đối với đơn hàng đã thanh toán thành công (PAID / COMPLETED). Trạng thái hiện tại: ${order.status}`,
            );
            return;
          }
          if (!order.storeId || order.storeId !== this.storeContextService.currentStoreId() ||
              !this.auth.canAtStore(PERMISSIONS.ORDER.RETURN_REQUEST, order.storeId)) {
            this.errorMessage.set('Không có quyền tiếp nhận trả hàng tại Store của Order.'); return;
          }
          if (!order.items?.length || order.items.some(line => !line.id || !Number.isFinite(line.unitPrice) || !Number.isFinite(line.quantity) || line.quantity <= 0)) {
            this.errorMessage.set('Order thiếu snapshot dòng hàng hợp lệ; không thể tạo hồ sơ.'); return;
          }
          this.matchedOrder.set(order);
          this.initializeReturnItems(order);
          this.step.set(2);
        },
        error: (err) => {
          this.logger.error('Lỗi khi tra cứu đơn hàng đổi trả:', err);
          this.errorMessage.set('Không tìm thấy đơn hàng hoặc đơn hàng không hợp lệ để đổi trả.');
        },
      });
  }

  private initializeReturnItems(order: OrderResponse): void {
    const items: ClientReturnItemDraft[] = (order.items || []).map((line) => {
      return {
        orderItemId: line.id,
        merchantProductId: line.merchantProductId,
        productName: line.productName,
        sku: line.sku,
        quantity: 0,
        maxReturnableQuantity: line.quantity,
        unitPrice: line.unitPrice,
        condition: 'GOOD',
        faultAssessment: 'UNKNOWN',
        // Invariant: NEVER default to RESTOCK! Default to PENDING
        proposedDisposition: 'PENDING',
        lotId: line.lotId,
        lotNumber: line.lotNumber,
        isVerifiedLot: !!line.lotId || !!line.lotNumber,
        photos: [],
        conditionNotes: '',
        customerReportedAt: this.customerReportedAt(),
      };
    });

    this.returnItems.set(items);
  }

  updateItemQuantity(index: number, qty: number): void {
    if (!Number.isFinite(qty)) { this.errorMessage.set("Số lượng không hợp lệ."); return; }
    this.returnItems.update((list) => {
      const copy = [...list];
      const target = copy[index];
      if (target) {
        const safeQty = Math.max(0, Math.min(target.maxReturnableQuantity, qty));
        copy[index] = { ...target, quantity: safeQty };
      }
      return copy;
    });
  }

  updateItemCondition(index: number, condition: ItemCondition): void {
    this.returnItems.update((list) => {
      const copy = [...list];
      const target = copy[index];
      if (target) {
        let disp = target.proposedDisposition;
        // Invariant: MOLDY cannot be RESTOCK
        if (condition === 'MOLDY' && disp === 'RESTOCK') {
          disp = 'QUARANTINE';
        }
        copy[index] = { ...target, condition, proposedDisposition: disp };
      }
      return copy;
    });
  }

  updateItemFaultAssessment(index: number, fault: FaultAttribution): void {
    this.returnItems.update((list) => {
      const copy = [...list];
      if (copy[index]) {
        copy[index] = { ...copy[index], faultAssessment: fault };
      }
      return copy;
    });
  }

  updateItemDisposition(index: number, disp: ReturnDisposition): void {
    this.returnItems.update((list) => {
      const copy = [...list];
      const target = copy[index];
      if (target) {
        // Enforce Invariant: MOLDY cannot be RESTOCK
        if (target.condition === 'MOLDY' && disp === 'RESTOCK') {
          this.errorMessage.set(
            'Quy tắc an toàn chất lượng: Sản phẩm ẩm mốc (MOLDY) tuyệt đối không được phép nhập lại kho bán (RESTOCK). Vui lòng chọn Cách ly (QUARANTINE) hoặc Tiêu hủy (DISPOSAL).',
          );
          return list;
        }
        this.errorMessage.set(null);
        copy[index] = { ...target, proposedDisposition: disp };
      }
      return copy;
    });
  }

  updateItemNotes(index: number, notes: string): void {
    this.returnItems.update((list) => {
      const copy = [...list];
      if (copy[index]) {
        copy[index] = { ...copy[index], conditionNotes: notes };
      }
      return copy;
    });
  }

  addPhotoEvidence(index: number, event: Event): void {
    const input = event.target as HTMLInputElement;
    if (!input.files || input.files.length === 0) return;

    const file = input.files[0];
    if (!['image/jpeg', 'image/png'].includes(file.type)) {
      this.errorMessage.set('Chỉ chọn ảnh JPEG hoặc PNG, tối đa 5 MiB.'); return;
    }
    if (file.size === 0 || file.size > 5 * 1024 * 1024) {
      this.errorMessage.set('Dung lượng ảnh không được vượt quá 5MB.');
      return;
    }

    const newPhoto: PhotoEvidenceItem = {
      id: crypto.randomUUID(),
      file,
      fileName: file.name,
      fileSize: file.size,
      fileUrl: URL.createObjectURL(file),
      isUploaded: false,
      uploadedAt: new Date().toISOString(),
    };

    this.returnItems.update((list) => {
      const copy = [...list];
      if (copy[index]) {
        const currentPhotos = copy[index].photos || [];
        copy[index] = { ...copy[index], photos: [...currentPhotos, newPhoto] };
      }
      return copy;
    });

    this.notificationService.info('Đã chọn ảnh. Ảnh được upload sau khi tạo hồ sơ; chưa phải bằng chứng đã lưu.');
    input.value = '';
  }

  removePhotoEvidence(itemIndex: number, photoId: string): void {
    this.returnItems.update((list) => {
      const copy = [...list];
      if (copy[itemIndex]) {
        const removed = copy[itemIndex].photos.find(p => p.id === photoId);
        if (removed?.fileUrl.startsWith('blob:')) URL.revokeObjectURL(removed.fileUrl);
        const filtered = (copy[itemIndex].photos || []).filter((p) => p.id !== photoId);
        copy[itemIndex] = { ...copy[itemIndex], photos: filtered };
      }
      return copy;
    });
  }

  goToStep2(): void {
    this.step.set(2);
  }

  goToStep3(): void {
    if (!this.hasSelectedItems()) {
      this.errorMessage.set('Vui lòng chọn ít nhất một sản phẩm cần hoàn trả (Số lượng > 0).');
      return;
    }
    this.errorMessage.set(null);
    this.step.set(3);
  }

  goToStep4(): void {
    if (this.hasMoldyRestockViolation()) {
      this.errorMessage.set(
        'Phát hiện vi phạm quy tắc an toàn chất lượng: Có sản phẩm ẩm mốc (MOLDY) đang chọn Nhập lại kho (RESTOCK). Vui lòng đổi sang Cách ly (QUARANTINE) hoặc Tiêu hủy (DISPOSAL).',
      );
      return;
    }
    this.errorMessage.set(null);
    this.step.set(4);
  }

  goToStep5(): void {
    this.errorMessage.set(null);
    this.step.set(5);
  }

  submitSalesReturn(): void {
    const order = this.matchedOrder();
    if (!order || this.isSubmitting() || this.createdReturnCase() || this.submissionUncertain()) return;
    if (order.storeId !== this.storeContextService.currentStoreId() || !this.auth.canAtStore(PERMISSIONS.ORDER.RETURN_REQUEST, order.storeId)) {
      this.errorMessage.set('Không có quyền hoặc Store đã thay đổi.'); return;
    }

    const selectedItems = this.returnItems().filter((item) => item.quantity > 0);
    if (selectedItems.length === 0) return;
    if (selectedItems.some(item => !Number.isFinite(item.quantity) || item.quantity > item.maxReturnableQuantity || !item.orderItemId)) {
      this.errorMessage.set('Snapshot hoặc số lượng trả không hợp lệ.'); return;
    }

    if (this.hasMoldyRestockViolation()) {
      this.errorMessage.set(
        'Không thể gửi hồ sơ: Sản phẩm ẩm mốc (MOLDY) không được phép nhập kho bán được.',
      );
      return;
    }

    const storeAtSubmission = this.storeContextService.currentStoreId();
    const generation = this.scopeGeneration;
    this.isSubmitting.set(true);
    this.errorMessage.set(null);

    const request: CreateReturnCaseRequest = {
      orderId: order.id,
      reason: this.returnReason().trim(),
      refundRequested: this.refundRequested(),
      items: selectedItems.map((item) => ({
        orderItemId: item.orderItemId,
        requestedQty: item.quantity,
        merchantProductId: item.merchantProductId,
        lotId: item.lotId,
      })),

    };

    this.returnService
      .createReturnCase(request)
      .pipe(
        finalize(() => { if (!this.detailsIncomplete()) this.isSubmitting.set(false); }),
        takeUntil(this.scopeStop), takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (response) => {
          if (generation !== this.scopeGeneration) return;
          if (response.orderId !== order.id || response.storeId !== order.storeId || storeAtSubmission !== this.storeContextService.currentStoreId()) {
            this.submissionUncertain.set(true); this.errorMessage.set('Response không đúng Order/Store. Dừng gửi lại và nhờ quản lý đối chiếu.'); return;
          }
          this.createdReturnCase.set(response);
          this.detailsIncomplete.set(true); this.step.set(5);
          this.completeIntakeDetails();
        },
        error: (err: { status?: number }) => {
          if (!err?.status || err.status >= 500) this.submissionUncertain.set(true);
          this.logger.error('Tạo ReturnCase chưa xác minh kết quả', { status: err?.status });
          const message = err.status === 401 ? 'Phiên đăng nhập hết hạn.' :
            err.status === 403 ? 'Không có quyền thực hiện tại Store này.' :
            err.status === 404 ? 'Không tìm thấy Order hoặc endpoint chưa triển khai.' :
            err.status === 409 ? 'Xung đột hoặc yêu cầu trùng, hãy đối chiếu danh sách hồ sơ.' :
            'Yêu cầu không hợp lệ, số lượng có thể vượt số còn được trả. Hãy đối chiếu hồ sơ trên server.';
          this.errorMessage.set(this.submissionUncertain() ? 'Kết quả chưa xác minh. Không gửi lại; tra cứu hồ sơ tại danh sách hoặc nhờ quản lý đối chiếu trước khi tạo mới.' : message);
        },
      });
  }

  completeIntakeDetails(): void {
    const c = this.createdReturnCase();
    if (!c || this.detailsActive || this.submissionUncertain() || c.storeId !== this.storeContextService.currentStoreId() || !this.auth.canAtStore(PERMISSIONS.ORDER.RETURN_REQUEST, c.storeId)) return;
    const generation = this.scopeGeneration;
    this.isSubmitting.set(true); this.errorMessage.set(null); this.detailsActive = true;
    let request;
    try { request = this.intake.complete(c, this.returnItems().map(d => ({...d, customerReportedAt: this.customerReportedAt()}))); }
    catch { this.detailsActive = false; this.isSubmitting.set(false); this.errorMessage.set(`Hồ sơ ${c.returnNo} đã được tạo. Ảnh/dòng hàng cần đối chiếu; không tạo hồ sơ mới.`); return; }
    request.pipe(finalize(() => { if (generation === this.scopeGeneration) { this.detailsActive = false; this.isSubmitting.set(false); } }), takeUntil(this.scopeStop), takeUntilDestroyed(this.destroyRef)).subscribe({
      next: result => {
        if (generation !== this.scopeGeneration || result.id !== c.id || result.storeId !== c.storeId) return;
        this.createdReturnCase.set(result); this.detailsIncomplete.set(false);
        this.notificationService.success(`Đã lưu hồ sơ ${result.returnNo}, ảnh và kiểm tra sơ bộ. Chưa chi hoàn tiền.`);
        this.returnCompleted.emit(result);
      },
      error: (err: {status?: number}) => {
        if (generation !== this.scopeGeneration) return;
        if (!err.status || err.status >= 500) this.submissionUncertain.set(true);
        this.errorMessage.set(`Hồ sơ ${c.returnNo} (${c.id}) đã tồn tại. Chưa hoàn tất ảnh/kiểm tra sơ bộ. Không tạo lại hồ sơ; ${this.submissionUncertain() ? 'kết quả upload chưa chắc chắn, tải hồ sơ ở trang quản lý trước khi tiếp tục.' : 'có thể tiếp tục lưu vào chính hồ sơ này.'}`);
      },
    });
  }

  private revokePhotoUrls(): void {
    this.returnItems().forEach(item => item.photos.forEach(photo => {
      if (photo.fileUrl.startsWith('blob:')) URL.revokeObjectURL(photo.fileUrl);
    }));
  }

  onCancel(): void {
    if (this.isSubmitting()) return;
    if (!this.detailsIncomplete()) this.revokePhotoUrls();
    this.close.emit();
  }
}
