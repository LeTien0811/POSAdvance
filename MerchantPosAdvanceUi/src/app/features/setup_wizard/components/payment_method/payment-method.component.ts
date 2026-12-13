import { Component, input, output } from '@angular/core';
import { NgIcon } from '@ng-icons/core';

export interface LinkedBankData {
  bankName: string;
  accountNumber: string;
  accountName: string;
}

export interface PaymentMethod {
  id: string;
  name: string;
  technicalNature: string;
  risk: string;
  taxValue: string;
  badge: string;
  badgeColor: string;
  icon: string;
  requiresBank: boolean;
  statusText: string;
}

@Component({
  selector: 'app-payment-method-component',
  templateUrl: 'payment-method.component.html',
  imports: [NgIcon],
})
export class PaymentMethodComponent {
  activateCallback = input<Function>();
  setActiveView = input<Function>();

  bankConfigUpdated = output<LinkedBankData>();

  hasLinkedBank = false;
  linkedBankData: LinkedBankData = {
    bankName: '',
    accountNumber: '',
    accountName: '',
  };

  paymentMethods: PaymentMethod[] = [
    {
      id: 'CASH',
      name: 'Tiền mặt (CASH)',
      technicalNature: 'Giao dịch vật lý tại quầy.',
      risk: 'Cao (thất thoát nội bộ, nhầm tiền thừa).',
      taxValue: 'Ghi nhận doanh thu trực tiếp.',
      badge: 'Thủ công',
      badgeColor: 'bg-slate-100 text-slate-700 dark:bg-slate-800 dark:text-slate-400',
      icon: '💵',
      requiresBank: false,
      statusText: 'Sẵn sàng sử dụng',
    },
    {
      id: 'STATIC_QR_MANUAL',
      name: 'QR Tĩnh cá nhân',
      technicalNature: 'Quét QR tài khoản của chủ, khách tự gõ số tiền và nội dung.',
      risk: 'Rất cao (Fake bill, gõ sai số tiền).',
      taxValue: 'Ghi nhận doanh thu, nhưng đối soát sổ phụ ngân hàng phải làm bằng tay.',
      badge: 'Cảnh báo rủi ro',
      badgeColor: 'bg-amber-100 text-amber-700 dark:bg-amber-900/30 dark:text-amber-400',
      icon: '📱',
      requiresBank: false,
      statusText: 'Cần đối soát tay',
    },
    {
      id: 'SYSTEM_GATEWAY_DYNAMIC_QR',
      name: 'Thanh toán Tự động',
      technicalNature:
        'Hệ thống tự sinh VietQR động (chứa sẵn mã đơn + số tiền chính xác) hoặc quẹt thẻ.',
      risk: 'Gần như bằng 0 (chặn đứng 100% fake bill).',
      taxValue:
        'Tự động đối soát 100%: Khớp mã giao dịch ngân hàng với hóa đơn bán hàng để xuất tờ khai thuế.',
      badge: 'Khuyên dùng',
      badgeColor: 'bg-emerald-100 text-emerald-700 dark:bg-emerald-900/30 dark:text-emerald-400',
      icon: '⚡',
      requiresBank: true,
      statusText: 'Cần liên kết ngân hàng',
    },
  ];

  openBankModal(): void {
    this.hasLinkedBank = true;
    this.linkedBankData = {
      bankName: 'MBBank (Quân Đội)',
      accountNumber: '0987654321',
      accountName: 'NGUYEN VAN A',
    };
    this.bankConfigUpdated.emit(this.linkedBankData);
    const setActive = this.setActiveView();
    if (setActive) {
      setActive();
    }
  }
}
