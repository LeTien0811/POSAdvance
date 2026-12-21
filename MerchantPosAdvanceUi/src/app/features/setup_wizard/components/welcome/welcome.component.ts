import { Component, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SetupWizardStateService } from '../../../../core/services/merchants/setup-wizard-state.service';
import { MerchantActivitiesSelectorComponent } from '../merchant_activities_selector/merchant-activities-selector.component';
import { GroupCapability } from '../../../../shared/interfaces/setup_wizard_request.interface';

interface CapabilityOption {
  readonly code: GroupCapability;
  readonly label: string;
  readonly summary: string;
  readonly readinessHint: string;
}

@Component({
  selector: 'app-welcome-component',
  templateUrl: 'welcome.component.html',
  imports: [FormsModule, MerchantActivitiesSelectorComponent],
  standalone: true,
})
export class WelcomeComponent {
  readonly wizardState = inject(SetupWizardStateService);

  protected readonly capabilities: readonly CapabilityOption[] = [
    {
      code: 'SALES',
      label: 'Bán hàng & Đơn hàng',
      summary: 'Mặc định khuyên dùng: kích hoạt quầy bán hàng POS và quản lý đơn hàng cho cửa hàng đầu tiên.',
      readinessHint: 'Sẵn sàng ngay khi cửa hàng đầu tiên được khởi tạo.',
    },
    {
      code: 'INVENTORY',
      label: 'Quản lý kho',
      summary: 'Theo dõi tồn kho, nhập hàng và kiểm kê tại các điểm bán.',
      readinessHint: 'Sẵn sàng theo chi nhánh cửa hàng được kích hoạt.',
    },
    {
      code: 'FINANCE',
      label: 'Thu chi & Dòng tiền',
      summary: 'Chưa tự động chọn: cần thiết lập tài khoản tiền/ngân hàng thực tế sau khi vào hệ thống.',
      readinessHint: 'Chọn ngay khi chưa có tài khoản tiền sẽ bị từ chối ở bước khởi tạo; bạn có thể bật sau.',
    },
  ];

  isSelected(code: GroupCapability): boolean {
    return this.wizardState.selectedCapabilities().has(code);
  }

  toggleCapability(code: GroupCapability): void {
    this.wizardState.toggleCapability(code);
  }
}
