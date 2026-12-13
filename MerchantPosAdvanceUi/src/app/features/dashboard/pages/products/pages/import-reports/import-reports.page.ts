import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { TableModule } from 'primeng/table';
import { SkeletonModule } from 'primeng/skeleton';
import { ChartModule } from 'primeng/chart';
import { DatePickerModule } from 'primeng/datepicker';
import { DrawerModule } from 'primeng/drawer';
import { ImportReportService } from '../../../../../../core/services/products/import-report.service';
import { finalize } from 'rxjs/operators';
import { MessageService } from 'primeng/api';
import { GoodsReceipt } from '../../../../../../shared/interfaces/good_reciept.interface';

@Component({
  selector: 'app-import-reports',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    TableModule,
    SkeletonModule,
    ChartModule,
    DatePickerModule,
    DrawerModule,
  ],
  templateUrl: './import-reports.page.html',
})
export class ImportReportsPage implements OnInit {
  public reportService = inject(ImportReportService);
  private messageService = inject(MessageService);

  isLoading = signal(true);
  isChartLoading = signal(true);

  dateRange = signal<Date[]>([]);
  chartData = signal<{ bar: any; doughnut: any } | null>(null);

  isSidebarOpen = signal(false);
  selectedReport = signal<GoodsReceipt | null>(null);

  // chart options
  barOptions: any;
  doughnutOptions: any;

  ngOnInit() {
    this.initChartOptions();
    this.fetchData();
  }

  initChartOptions() {
    this.barOptions = {
      responsive: true,
      maintainAspectRatio: false,
      plugins: {
        legend: { display: false },
      },
      scales: {
        y: { beginAtZero: true },
      },
    };

    this.doughnutOptions = {
      responsive: true,
      maintainAspectRatio: false,
      plugins: {
        legend: { position: 'bottom' },
      },
    };
  }

  fetchData() {
    this.isLoading.set(true);
    this.isChartLoading.set(true);

    const fromDate = this.dateRange()?.[0]?.toISOString();
    const toDate = this.dateRange()?.[1]?.toISOString();

    this.reportService.getKpi(fromDate, toDate).subscribe((res) => {
      this.isLoading.set(false);
    });

    this.reportService.getChartData(fromDate, toDate).subscribe((res) => {
      this.isChartLoading.set(false);
    });

    this.reportService
      .getReports({
        fromDate: this.dateRange()?.[0]?.toISOString(),
        toDate: this.dateRange()?.[1]?.toISOString(),
        page: 0,
        size: 100,
      })
      .pipe(finalize(() => this.isLoading.set(false)))
      .subscribe({
        next: () => {
          console.log(this.reportService.goodReciepts());
        },
      });
  }

  onDateFilterChange() {
    this.fetchData();
  }

  viewDetails(report: GoodsReceipt) {
    this.selectedReport.set(report);
    this.isSidebarOpen.set(true);
  }
}
