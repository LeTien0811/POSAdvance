import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS, ACTION_POLICIES } from '../../../../../../core/authorization/permissions';
import { HasPermissionDirective } from '../../../../../../core/authorization/has-permission.directive';
import { Component, OnInit, inject, signal, DestroyRef } from '@angular/core';
import { CommonModule } from '@angular/common';
import { TableModule } from 'primeng/table';
import { SkeletonModule } from 'primeng/skeleton';
import { ButtonModule } from 'primeng/button';
import { finalize, switchMap, takeWhile, catchError } from 'rxjs/operators';
import { timer, of } from 'rxjs';
import { MessageService } from 'primeng/api';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { BankAccountModalComponent } from './components/bank-account-modal/bank-account-modal.component';
import {
  BankAccount,
  BankAccountPayload,
  PayosStatus,
  PosKey,
} from '../../../../../../shared/interfaces/bank-post.interface';
import { BankPosService } from '../../../../../../core/services/finance/bank-pos.service';

@Component({
  selector: 'app-bank-pos',
  standalone: true,
  imports: [HasPermissionDirective, CommonModule, TableModule, SkeletonModule, ButtonModule, BankAccountModalComponent],
  templateUrl: './bank-pos.page.html',
  host: {
    class: 'block h-full',
  },
})
export class BankPosPage implements OnInit {
  readonly authorization = inject(AuthorizationFacade);
  get permissions() { return PERMISSIONS; }
  get actions() { return ACTION_POLICIES; }
  private bankPosService = inject(BankPosService);
  private messageService = inject(MessageService);
  private destroyRef = inject(DestroyRef);

  isBankLoading = signal(true);
  isPosLoading = signal(true);
  isSavingBank = signal(false);

  bankAccount = signal<BankAccount | null>(null);
  posKeys = signal<PosKey[]>([]);
  isBankModalOpen = signal(false);

  ngOnInit() {
    this.fetchData();
  }

  fetchData() {
    if (!this.authorization.context.currentStoreId()) { this.isBankLoading.set(false); this.isPosLoading.set(false); return; }
    this.isBankLoading.set(true);
    this.isPosLoading.set(true);

    this.bankPosService
      .getBankAccount()
      .pipe(finalize(() => this.isBankLoading.set(false)))
      .subscribe({
        next: (data) => {
          this.bankAccount.set(data);
          this.checkAndStartPolling();
        },
        error: () =>
          this.messageService.add({
            severity: 'error',
            summary: 'Lỗi',
            detail: 'Không thể tải thông tin ngân hàng',
          }),
      });

    this.isPosLoading.set(false);
  }

  openBankModal() {
    if (!this.authorization.context.currentStoreId() || !this.authorization.can(this.permissions.FINANCE.PAYMENT_CONFIGURATION)) return;
    this.isBankModalOpen.set(true);
  }

  closeBankModal() {
    this.isBankModalOpen.set(false);
  }

  onSaveBankAccount(payload: BankAccountPayload) {
    if (!this.authorization.context.currentStoreId() || !this.authorization.can(this.permissions.FINANCE.PAYMENT_CONFIGURATION)) return;
    this.isSavingBank.set(true);
    this.bankPosService
      .addBankAccount(payload)
      .pipe(finalize(() => this.isSavingBank.set(false)))
      .subscribe({
        next: (data) => {
          this.messageService.add({
            severity: 'success',
            summary: 'Thành công',
            detail: 'Đã thêm tài khoản ngân hàng',
          });
          this.bankAccount.set(data);
          this.closeBankModal();
          this.checkAndStartPolling();
        },
        error: () => {
          this.messageService.add({
            severity: 'error',
            summary: 'Lỗi',
            detail: 'Không thể thêm tài khoản ngân hàng',
          });
        },
      });
  }

  private checkAndStartPolling() {
    const account = this.bankAccount();
    if (account && account.payosStatus !== PayosStatus.VERIFIED) {
      // Bắt đầu polling mỗi 10 giây
      timer(0, 10000)
        .pipe(
          switchMap(() =>
            this.bankPosService
              .getBankAccount()
              .pipe(catchError(() => of({ payosStatus: PayosStatus.UNLINKED }))),
          ),
          takeWhile((status: any) => status.payosStatus !== PayosStatus.VERIFIED, true), // Dừng khi status = VERIFIED
          takeUntilDestroyed(this.destroyRef), // Dọn dẹp khi component destroy
        )
        .subscribe((status: any) => {
          if (status.payosStatus === PayosStatus.VERIFIED) {
            this.messageService.add({
              severity: 'info',
              summary: 'Thông báo',
              detail: 'Tài khoản đã được xác thực thành công!',
            });
            this.bankAccount.update((acc: any) =>
              acc ? { ...acc, payosStatus: PayosStatus.VERIFIED } : acc,
            );
          }
        });
    }
  }

  lockPosKey(id: string) {
    if (!this.authorization.canAccess(this.actions.UNIMPLEMENTED)) return;
    this.bankPosService.lockPosKey(id).subscribe({
      next: () => {
        this.messageService.add({
          severity: 'warn',
          summary: 'Cảnh báo',
          detail: 'Đã khóa khẩn cấp POS Key!',
        });
        this.posKeys.update((keys) =>
          keys.map((k) => (k.id === id ? { ...k, status: 'LOCKED' } : k)),
        );
      },
      error: () => {
        this.messageService.add({
          severity: 'error',
          summary: 'Lỗi',
          detail: 'Không thể khóa POS Key',
        });
      },
    });
  }
}
