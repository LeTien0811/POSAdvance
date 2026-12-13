import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { map } from 'rxjs/operators';
import { CashflowKPI, CashflowChart } from '../../../shared/interfaces/cashflow.interface';
import { FinanceManagementService } from './finance-management.service';
import { FinanceOverviewDto } from '../../../shared/interfaces/finance-management.interface';

export interface CashflowOverviewResponse {
  kpi: CashflowKPI;
  chart: CashflowChart;
  rawOverview?: FinanceOverviewDto;
}

@Injectable({
  providedIn: 'root',
})
export class CashflowService {
  private readonly financeService = inject(FinanceManagementService);

  getOverview(
    storeIdOrStartDate?: string,
    startDateOrEndDate?: string,
    endDateParam?: string,
  ): Observable<CashflowOverviewResponse> {
    // Flexible parameters handling:
    // (storeId, startDate, endDate) or (startDate, endDate)
    let storeId: string | undefined;
    let startDate: string | undefined;
    let endDate: string | undefined;

    if (endDateParam !== undefined) {
      storeId = storeIdOrStartDate;
      startDate = startDateOrEndDate;
      endDate = endDateParam;
    } else {
      startDate = storeIdOrStartDate;
      endDate = startDateOrEndDate;
    }

    return this.financeService
      .getOverview({
        storeId: storeId || undefined,
        startDate: startDate || undefined,
        endDate: endDate || undefined,
      })
      .pipe(
        map((overview: FinanceOverviewDto) => {
          const totalIn = overview.totalSuccessfulAmount || 0;
          const totalOut = overview.confirmedRefundAmount || 0;
          const netProfit = null; // Payment inflow/refund alone is not profit evidence.
          const pendingSettlement = null; // Pending Payment is not bank settlement evidence.

          const kpi: CashflowKPI = {
            totalIn,
            totalOut,
            netProfit,
            pendingSettlement,
          };

          // Build line chart from dailyRevenues
          const daily = overview.dailyRevenues || [];
          const lineLabels = daily.map((d) => d.date);
          const lineAmounts = daily.map((d) => d.totalAmount);

          const lineChartData = {
            labels: lineLabels.length > 0 ? lineLabels : ['Hôm nay'],
            datasets: [
              {
                label: 'Doanh thu thu về (VND)',
                data: lineAmounts.length > 0 ? lineAmounts : [totalIn],
                fill: false,
                borderColor: '#7a4df5',
                tension: 0.4,
              },
            ],
          };

          // Build doughnut chart from paymentMethodBreakdowns
          const methods = overview.paymentMethodBreakdowns || [];
          const doughnutLabels = methods.map((m) => m.label || m.paymentMethod);
          const doughnutData = methods.map((m) => m.totalAmount);

          const doughnutChartData = {
            labels: doughnutLabels.length > 0 ? doughnutLabels : ['VietQR / PayOS', 'Tiền mặt'],
            datasets: [
              {
                data: doughnutData.length > 0 ? doughnutData : [totalIn, 0],
                backgroundColor: ['#7a4df5', '#40c4aa', '#fbd982', '#df1c41', '#808897'],
              },
            ],
          };

          const chart: CashflowChart = {
            lineChartData,
            doughnutChartData,
          };

          return { kpi, chart, rawOverview: overview };
        }),
      );
  }
}
