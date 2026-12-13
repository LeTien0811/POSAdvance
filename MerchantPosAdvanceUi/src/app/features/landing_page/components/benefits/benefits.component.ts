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
      id: 'reconciliation',
      title: 'Đối soát dòng tiền tự động',
      description:
        'Tự động khớp lệnh giao dịch ngân hàng qua VietQR và cổng PayOS vào từng hóa đơn bán lẻ, loại bỏ nguy cơ gian lận và sai sót thu ngân.',
      iconName: 'heroScaleMini',
      tag: 'Thời gian thực',
    },
    {
      id: 'tax-prep',
      title: 'Dữ liệu phục vụ kê khai thuế',
      description:
        'Hỗ trợ trích xuất và phân loại doanh thu chịu thuế, số hóa chứng từ bán hàng theo đúng định hướng Thông tư 99/2025/TT-BTC và TT 88/2021/TT-BTC.',
      iconName: 'heroDocumentChartBarMini',
      tag: 'Kế toán chuẩn mực',
    },
    {
      id: 'inventory-pricing',
      title: 'Quản lý kho & Bảng giá linh hoạt',
      description:
        'Kiểm soát hàng tồn kho đa biến thể (màu sắc, kích cỡ), cảnh báo chạm ngưỡng an toàn và thiết lập chính sách giá chiết khấu thông minh.',
      iconName: 'heroCubeMini',
      tag: 'Vận hành tối ưu',
    },
    {
      id: 'cashflow-ledger',
      title: 'Sổ quỹ & Nhật ký thu chi',
      description:
        'Ghi nhận toàn bộ luồng tiền mặt và tiền gửi ngân hàng theo từng ca làm việc, hỗ trợ chốt ca và kết chuyển số dư minh bạch đến từng đồng.',
      iconName: 'heroBanknotesMini',
      tag: 'Minh bạch 100%',
    },
  ];

  onExploreMore(): void {
    this.router.navigate(['/setup-wizard']);
  }
}
