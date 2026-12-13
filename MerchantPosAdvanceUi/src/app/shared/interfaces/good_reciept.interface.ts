export interface GoodsReceipt {
  id: string | number;
  merchantId: string | number;
  receiptCode: string | number;
  totalAmount: string;
  note: string;
  createdBy: string;
  createdAt: string;
}

export interface GoodsReceiptRequest {
  fromDate?: string;
  toDate?: string;
  page: number;
  size: number;
}

export interface GoodReceiptKpi {
  totalValue: number;
  totalQuantity: number;
  totalInvoices: number;
}

export interface Dataset {
  label: string;
  data: number[];
  backgroundColor: {};
  hoverBackgroundColor: {};
}

export interface GoodReceiptBar {
  data: {
    labels: string[];
    datasets: Dataset[];
  };
  options: any;
}

export interface GoodReceiptDoughut {
  data: {
    labels: string[];
    datasets: Dataset[];
  };
}
