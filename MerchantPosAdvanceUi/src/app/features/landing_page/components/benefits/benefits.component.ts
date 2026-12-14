import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Router } from '@angular/router';
import { NgIcon } from '@ng-icons/core';

export interface BenefitFeature {
  id: string;
  title: string;
  description: string;
  iconName: string;
  tag: string;
}

@Component({
  selector: 'app-benefits-component-landing',
  standalone: true,
  imports: [CommonModule, NgIcon],
  templateUrl: './benefits.component.html',
  styleUrls: ['./benefits.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BenefitsComponentLanding {
  private readonly router = inject(Router);

  readonly benefits: BenefitFeature[] = [
    {
      id: 'group-first',
      title: 'Khởi tạo Group-first nguyên tử',
      description:
        'Tạo đồng thời Group, Doanh nghiệp và Cửa hàng đầu tiên qua hợp đồng idempotent với UUID Idempotency-Key, bảo toàn bản nháp khi gián đoạn.',
      iconName: 'heroBuildingLibraryMini',
      tag: 'Group → Merchant → Store',
    },
    {
      id: 'backend-rbac',
      title: 'Phân quyền xác minh từ Backend',
      description:
        'Điều hướng và hành động dựa trên Core Membership và danh mục View/Action, cô lập ngữ cảnh theo từng Doanh nghiệp và Cửa hàng.',
      iconName: 'heroScaleMini',
      tag: 'Fail-closed RBAC',
    },
    {
      id: 'sales-inventory',
      title: 'Sẵn sàng bán hàng & mở rộng kho',
      description:
        'Ưu tiên thiết lập nhánh bán hàng (SALES) trước, chỉ kích hoạt quản lý kho (INVENTORY) khi chi nhánh đáp ứng điều kiện sẵn sàng từ Core.',
      iconName: 'heroCubeMini',
      tag: 'Capability Readiness',
    },
    {
      id: 'finance-ledger',
      title: 'Đối soát dòng tiền & sổ cái minh bạch',
      description:
        'Hỗ trợ theo dõi ca làm việc, sổ quỹ và dữ liệu đối soát khi doanh nghiệp đã cấu hình tài khoản tài chính (MoneyAccount) hoạt động thực tế.',
      iconName: 'heroBanknotesMini',
      tag: 'Dữ liệu thực tế',
    },
  ];

  onExploreMore(): void {
    this.router.navigate(['/workspace-start']);
  }
}
