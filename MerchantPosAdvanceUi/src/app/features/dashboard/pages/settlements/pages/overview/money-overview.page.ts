import { Component, OnInit, inject, signal, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { finalize } from 'rxjs/operators';
import { MessageService } from 'primeng/api';
import { DatePickerModule } from 'primeng/datepicker';
import { ChartModule } from 'primeng/chart';
import { SkeletonModule } from 'primeng/skeleton';
import { CashflowService } from '../../../../../../core/services/finance/cashflow.service';
import { CashflowKPI, CashflowChart } from '../../../../../../shared/interfaces/cashflow.interface';

@Component({
  selector: 'app-money-overview',
  standalone: true,
  imports: [CommonModule, FormsModule, DatePickerModule, ChartModule, SkeletonModule],
  providers: [MessageService],
  templateUrl: './money-overview.page.html',
  host: { class: 'block h-full' },
})
export class MoneyOverviewPage implements OnInit {
  private readonly cashflowService = inject(CashflowService);
  private readonly messageService = inject(MessageService);

  // State
  loading = signal<boolean>(true);
  kpiData = signal<CashflowKPI | null>(null);
  chartData = signal<CashflowChart | null>(null);
  dateRange = signal<Date[] | null>(null);

  // Derived State
  isEmpty = computed(() => !this.loading() && !this.kpiData() && !this.chartData());
  isPopulated = computed(() => !this.loading() && (this.kpiData() || this.chartData()));

  // Chart Options
  lineChartOptions: any;
  doughnutChartOptions: any;

  ngOnInit() {
    this.initChartOptions();
    this.fetchData();
  }

  onDateChange(dates: Date[]) {
    if (dates && dates.length === 2 && dates[0] && dates[1]) {
      const startDate = dates[0].toISOString().split('T')[0];
      const endDate = dates[1].toISOString().split('T')[0];
      this.messageService.add({
        severity: 'info',
        summary: 'Đang tải',
        detail: `Đang tải dữ liệu từ ${startDate} đến ${endDate}...`,
      });
      this.fetchData(startDate, endDate);
    } else if (!dates || dates.length === 0) {
      this.messageService.add({
        severity: 'info',
        summary: 'Đang tải',
        detail: 'Đang tải dữ liệu tất cả thời gian...',
      });
      this.fetchData();
    }
  }

  fetchData(startDate?: string, endDate?: string) {
    this.loading.set(true);

    this.cashflowService
      .getOverview(startDate, endDate)
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (response) => {
          this.kpiData.set(response.kpi);

          const chartInfo = response.chart;
          if (chartInfo) {
            const docStyle = getComputedStyle(document.documentElement);
            // Đảm bảo sử dụng màu đồng bộ dự án cho biểu đồ tròn
            if (chartInfo.doughnutChartData && chartInfo.doughnutChartData.datasets) {
              chartInfo.doughnutChartData.datasets.forEach((ds: any) => {
                if (!ds.backgroundColor) {
                  ds.backgroundColor = [
                    docStyle.getPropertyValue('--color-primary-200') || '#7a4df5',
                    docStyle.getPropertyValue('--color-alertSuccess-100') || '#40c4aa',
                    docStyle.getPropertyValue('--color-alertWarning-100') || '#fbd982',
                    docStyle.getPropertyValue('--color-alertError-100') || '#df1c41',
                    docStyle.getPropertyValue('--color-greyScale-400') || '#808897',
                  ];
                }
                if (!ds.hoverBackgroundColor) ds.hoverBackgroundColor = ds.backgroundColor;
              });
            }
            // Đảm bảo sử dụng màu đồng bộ dự án cho biểu đồ đường
            if (chartInfo.lineChartData && chartInfo.lineChartData.datasets) {
              chartInfo.lineChartData.datasets.forEach((ds: any, index: number) => {
                const colors = [
                  docStyle.getPropertyValue('--color-primary-200') || '#7a4df5',
                  docStyle.getPropertyValue('--color-alertSuccess-100') || '#40c4aa',
                ];
                if (!ds.borderColor) ds.borderColor = colors[index % colors.length];
                if (ds.tension === undefined) ds.tension = 0.4;
              });
            }
          }
          this.chartData.set(chartInfo);
          this.messageService.add({
            severity: 'success',
            summary: 'Thành công',
            detail: 'Dữ liệu tổng quan đã được tải.',
          });
        },
        error: (err) => {
          console.error(err);
        },
      });
  }

  initChartOptions() {
    const documentStyle = getComputedStyle(document.documentElement);
    const textColor = documentStyle.getPropertyValue('--color-greyScale-900') || '#1a1b25';
    const textColorSecondary = documentStyle.getPropertyValue('--color-greyScale-500') || '#666d80';
    const surfaceBorder = documentStyle.getPropertyValue('--color-greyScale-100') || '#dfe1e6';

    this.lineChartOptions = {
      maintainAspectRatio: false,
      aspectRatio: 1.5,
      plugins: {
        legend: {
          labels: { color: textColor },
        },
      },
      scales: {
        x: {
          ticks: { color: textColorSecondary },
          grid: { color: surfaceBorder, drawBorder: false },
        },
        y: {
          ticks: { color: textColorSecondary },
          grid: { color: surfaceBorder, drawBorder: false },
        },
      },
    };

    this.doughnutChartOptions = {
      maintainAspectRatio: false,
      aspectRatio: 1,
      plugins: {
        legend: {
          labels: { color: textColor },
        },
      },
    };
  }
}
