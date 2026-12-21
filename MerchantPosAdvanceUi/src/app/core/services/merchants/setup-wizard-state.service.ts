import { Injectable, signal } from '@angular/core';
import { BusinessActivity } from '../../../shared/interfaces/business-activities.interface';
import { MerchantWizard } from '../../../shared/interfaces/merchant_wizard.interface';
import { StoreWizard } from '../../../shared/interfaces/store_wizard.interface';
import {
  GroupCapability,
  GroupSetupWizardRequest,
} from '../../../shared/interfaces/setup_wizard_request.interface';

@Injectable({
  providedIn: 'root',
})
export class SetupWizardStateService {
  public groupName = signal<string>('');
  public groupTimeZoneId = signal<string>('Asia/Ho_Chi_Minh');
  /** Ưu tiên SALES mặc định; không tự động chọn FINANCE khi chưa có MoneyAccount thật. */
  public selectedCapabilities = signal<Set<GroupCapability>>(new Set<GroupCapability>(['SALES']));

  /** Lưu bản nháp trong bộ nhớ để giữ nguyên dữ liệu giữa các bước và khi lỗi có thể khôi phục. */
  public merchantDraft = signal<MerchantWizard | null>(null);
  public storeDraft = signal<StoreWizard | null>(null);

  public merchantActivityIds = signal<Set<string>>(new Set());
  public merchantPrimaryActivityId = signal<string | null>(null);

  public merchantSelectedActivities = signal<BusinessActivity[]>([]);

  public storeActivityIds = signal<Set<string>>(new Set());
  public storePrimaryActivityId = signal<string | null>(null);

  public validationErrors = signal<Record<string, string>>({});
  public currentStep = signal<number>(0);
  public taxSupportRequested = signal(false);

  private draftIdempotencyKey: string | null = null;
  private draftPayloadFingerprint: string | null = null;

  toggleCapability(capability: GroupCapability): void {
    const next = new Set(this.selectedCapabilities());
    if (next.has(capability)) {
      if (next.size <= 1) {
        return;
      }
      next.delete(capability);
    } else {
      next.add(capability);
    }
    this.selectedCapabilities.set(next);
    this.clearError('selected');
  }

  /**
   * Trả về cùng UUID Idempotency-Key khi retry cùng payload (timeout/5xx/mất mạng).
   * Chỉ cấp UUID mới khi bắt đầu draft mới hoặc khi payload đã thay đổi có chủ đích.
   */
  resolveIdempotencyKey(payload: GroupSetupWizardRequest): string {
    const fingerprint = this.computeFingerprint(payload);
    if (!this.draftIdempotencyKey) {
      this.draftIdempotencyKey = this.generateUuid();
      this.draftPayloadFingerprint = fingerprint;
      return this.draftIdempotencyKey;
    }
    if (this.draftPayloadFingerprint !== fingerprint) {
      this.draftIdempotencyKey = this.generateUuid();
      this.draftPayloadFingerprint = fingerprint;
    }
    return this.draftIdempotencyKey;
  }

  /** Đọc khóa bản nháp hiện tại để hiển thị tham chiếu (chỉ là UUID kỹ thuật, không chứa PII). */
  currentDraftKey(): string | null {
    return this.draftIdempotencyKey;
  }

  /** Tạo khóa bản nháp mới rõ ràng khi người dùng xác nhận gửi lại sau xung đột 409. */
  regenerateDraftKey(): void {
    this.draftIdempotencyKey = null;
    this.draftPayloadFingerprint = null;
  }

  resetDraftKey(): void {
    this.draftIdempotencyKey = null;
    this.draftPayloadFingerprint = null;
  }

  clearAllDrafts(): void {
    this.resetDraftKey();
    this.merchantDraft.set(null);
    this.storeDraft.set(null);
    this.merchantActivityIds.set(new Set());
    this.merchantPrimaryActivityId.set(null);
    this.merchantSelectedActivities.set([]);
    this.storeActivityIds.set(new Set());
    this.storePrimaryActivityId.set(null);
    this.validationErrors.set({});
    this.groupName.set('');
    this.taxSupportRequested.set(false);
    this.currentStep.set(0);
    this.groupTimeZoneId.set('Asia/Ho_Chi_Minh');
    this.selectedCapabilities.set(new Set<GroupCapability>(['SALES']));
  }

  setErrors(errors: Record<string, string>): void {
    this.validationErrors.set(errors);
  }

  clearError(fieldName: string): void {
    const currentErrors = { ...this.validationErrors() };
    let changed = false;
    for (const candidate of [fieldName, `organization.${fieldName}`]) {
      if (currentErrors[candidate]) {
        delete currentErrors[candidate];
        changed = true;
      }
    }
    if (changed) {
      this.validationErrors.set(currentErrors);
    }
  }

  getError(fieldName: string): string | null {
    const errors = this.validationErrors();
    return errors[fieldName] || errors[`organization.${fieldName}`] || null;
  }

  private computeFingerprint(payload: GroupSetupWizardRequest): string {
    const normalized = {
      ...payload,
      selected: [...payload.selected].sort(),
    };
    return JSON.stringify(normalized);
  }

  private generateUuid(): string {
    if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
      return crypto.randomUUID();
    }
    return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
      const r = (Math.random() * 16) | 0;
      const v = c === 'x' ? r : (r & 0x3) | 0x8;
      return v.toString(16);
    });
  }
}
