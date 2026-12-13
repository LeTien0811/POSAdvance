export interface NotificationItem {
  id: string;
  title: string;
  detail: string;
  timeAgo: string;
  type: 'success' | 'warn' | 'info';
  isRead: boolean;
}

/**
 * Fixture dữ liệu mẫu thông báo cho Dashboard Nav (Demo Fixtures).
 * Tách riêng theo chuẩn FINPOS UI Clean Architecture (Section 5 & 8).
 * Không được nhồi nhét mảng mock data trực tiếp bên trong file Component TypeScript.
 */
export const DEMO_DASHBOARD_NOTIFICATIONS: NotificationItem[] = [
  {
    id: 'notif-1',
    title: 'Khớp đối soát VietQR tự động',
    detail: 'Đã ghi nhận +2.450.000 đ vào tài khoản doanh nghiệp.',
    timeAgo: '5 phút trước',
    type: 'success',
    isRead: false,
  },
  {
    id: 'notif-2',
    title: 'Biến động số dư PayOS',
    detail: 'Giao dịch đơn hàng #1042 đã thanh toán thành công: +1.800.000 đ.',
    timeAgo: '25 phút trước',
    type: 'success',
    isRead: false,
  },
  {
    id: 'notif-3',
    title: 'Cảnh báo hạn mức tồn kho',
    detail: 'Có 3 sản phẩm đạt ngưỡng tồn kho tối thiểu, cần kiểm tra nhập thêm.',
    timeAgo: '1 giờ trước',
    type: 'warn',
    isRead: false,
  },
];
