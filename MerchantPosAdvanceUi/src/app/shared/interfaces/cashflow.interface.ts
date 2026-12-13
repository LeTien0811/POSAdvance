export interface CashflowKPI {
  totalIn: number;
  totalOut: number;
  netProfit: number | null;
  pendingSettlement: number | null;
}

export interface CashflowChart {
  lineChartData: any;
  doughnutChartData: any;
}
