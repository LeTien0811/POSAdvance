export interface LandingNavItem {
  readonly id: string;
  readonly label: string;
}

export interface BusinessBenefitItem {
  readonly id: string;
  readonly title: string;
  readonly description: string;
  readonly targetSectionId: string;
}

export interface DemoPaymentMethod {
  readonly id: 'transfer' | 'cash' | 'card';
  readonly label: string;
  readonly description: string;
}

export interface DemoOrderLine {
  readonly name: string;
  readonly quantity: number;
  readonly amount: string;
}

export interface DemoInventoryRow {
  readonly code: string;
  readonly name: string;
  readonly location: string;
  readonly quantity: number;
  readonly status: 'ok' | 'low';
  readonly statusLabel: string;
}

export interface DemoFinanceMonth {
  readonly label: string;
  readonly revenuePercent: number;
  readonly expensePercent: number;
}

export type DemoRoleKey = 'system_owner' | 'location_manager' | 'cashier' | 'accountant';

export interface DemoRolePermission {
  readonly name: string;
  readonly detail: string;
  readonly level: 'full' | 'view' | 'none';
  readonly badge: string;
}

export interface DemoRoleDefinition {
  readonly key: DemoRoleKey;
  readonly title: string;
  readonly workplace: string;
  readonly summary: string;
  readonly permissions: readonly DemoRolePermission[];
}

export interface DemoAiCitation {
  readonly id: 'c1' | 'c2' | 'c3';
  readonly label: string;
  readonly preview: string;
}

export const LANDING_NAV_ITEMS: readonly LandingNavItem[] = [
  { id: 'benefits', label: 'Lợi ích' },
  { id: 'sales', label: 'Bán hàng' },
  { id: 'inventory', label: 'Kho & Tài chính' },
  { id: 'organization', label: 'Tổ chức & Đội ngũ' },
  { id: 'assistant', label: 'Trợ lý AI' },
];

export const BUSINESS_BENEFITS: readonly BusinessBenefitItem[] = [
  {
    id: 'sales',
    title: 'Bán hàng gọn gàng tại quầy',
    description:
      'Lên đơn nhanh, tính tiền rõ ràng và ghi nhận thanh toán theo đúng ca làm việc của nhân viên.',
    targetSectionId: 'sales',
  },
  {
    id: 'inventory',
    title: 'Theo dõi tồn kho từng mặt hàng',
    description:
      'Nắm rõ số lượng còn lại tại từng điểm kinh doanh, nhận biết sớm hàng sắp hết để nhập kịp thời.',
    targetSectionId: 'inventory',
  },
  {
    id: 'finance',
    title: 'Rõ ràng thu chi và dòng tiền',
    description:
      'Ghi nhận khoản thu, khoản chi và tổng hợp báo cáo tài chính khi doanh nghiệp kích hoạt tài khoản hoạt động.',
    targetSectionId: 'finance',
  },
  {
    id: 'organization',
    title: 'Mở rộng từ một lên nhiều điểm bán',
    description:
      'Quản lý xuyên suốt từ hệ thống kinh doanh, đơn vị kinh doanh đến từng điểm kinh doanh mà không phải đổi phần mềm.',
    targetSectionId: 'organization',
  },
  {
    id: 'staff',
    title: 'Phân chia vai trò rõ ràng cho đội ngũ',
    description:
      'Mỗi nhân viên chỉ nhìn thấy đúng nơi làm việc và thực hiện đúng quyền hạn đã được giao.',
    targetSectionId: 'staff',
  },
  {
    id: 'assistant',
    title: 'Trợ lý AI hỗ trợ tra cứu công việc',
    description:
      'Đặt câu hỏi bằng tiếng Việt để tra cứu nhanh quy trình vận hành và thông tin tham khảo kèm nguồn dẫn.',
    targetSectionId: 'assistant',
  },
];

export const DEMO_ORDER_LINES: readonly DemoOrderLine[] = [
  { name: 'Cà phê sữa đá (Ly lớn)', quantity: 2, amount: '90.000 đ' },
  { name: 'Trà đào cam sả', quantity: 1, amount: '52.000 đ' },
  { name: 'Bánh sừng bò bơ tươi', quantity: 2, amount: '78.000 đ' },
];

export const DEMO_PAYMENT_METHODS: readonly DemoPaymentMethod[] = [
  {
    id: 'transfer',
    label: 'Chuyển khoản',
    description: 'Khung hiển thị chuyển khoản minh họa — không phải mã thanh toán thật.',
  },
  {
    id: 'cash',
    label: 'Tiền mặt',
    description: 'Ghi nhận thu tiền mặt và tính tiền thối ngay tại quầy bán hàng (minh họa).',
  },
  {
    id: 'card',
    label: 'Thẻ',
    description: 'Ghi nhận giao dịch thanh toán qua máy quẹt thẻ tại điểm kinh doanh (minh họa).',
  },
];

export const DEMO_INVENTORY_ROWS: readonly DemoInventoryRow[] = [
  {
    code: 'MH-104',
    name: 'Bình giữ nhiệt Inox 500ml',
    location: 'Điểm Quận 1',
    quantity: 68,
    status: 'ok',
    statusLabel: 'Ổn định',
  },
  {
    code: 'MH-208',
    name: 'Cà phê rang xay 250g',
    location: 'Điểm Quận 1',
    quantity: 9,
    status: 'low',
    statusLabel: 'Sắp hết',
  },
  {
    code: 'MH-311',
    name: 'Hộp trà thảo mộc nguyên lá',
    location: 'Điểm Thủ Đức',
    quantity: 54,
    status: 'ok',
    statusLabel: 'Ổn định',
  },
  {
    code: 'MH-401',
    name: 'Túi vải Canvas thương hiệu',
    location: 'Điểm Cầu Giấy',
    quantity: 11,
    status: 'low',
    statusLabel: 'Sắp hết',
  },
];

export const DEMO_FINANCE_MONTHS: readonly DemoFinanceMonth[] = [
  { label: 'T7', revenuePercent: 62, expensePercent: 41 },
  { label: 'T8', revenuePercent: 68, expensePercent: 44 },
  { label: 'T9', revenuePercent: 74, expensePercent: 46 },
  { label: 'T10', revenuePercent: 71, expensePercent: 45 },
  { label: 'T11', revenuePercent: 82, expensePercent: 50 },
  { label: 'T12', revenuePercent: 88, expensePercent: 53 },
];

/**
 * Dữ liệu minh họa phân chia vai trò, nơi làm việc và quyền hạn theo ngôn ngữ kinh doanh.
 * Phản ánh trung thực phạm vi quyền được xác nhận, không mô tả tính năng chưa nghiệm thu.
 */
export const DEMO_ROLE_DEFINITIONS: readonly DemoRoleDefinition[] = [
  {
    key: 'system_owner',
    title: 'Chủ hệ thống',
    workplace: 'Toàn bộ hệ thống kinh doanh',
    summary:
      'Quản lý thông tin hệ thống kinh doanh và thiết lập chức năng ban đầu; quyền tác nghiệp tại từng điểm bán áp dụng theo quyền hạn được gán.',
    permissions: [
      {
        name: 'Quản lý danh mục & thiết lập hệ thống kinh doanh',
        detail: 'Xem danh sách đơn vị và quản lý cấu trúc hệ thống kinh doanh',
        level: 'full',
        badge: 'Quyền khởi tạo',
      },
      {
        name: 'Lựa chọn chức năng kinh doanh',
        detail: 'Bật và kiểm tra điều kiện sẵn sàng cho bán hàng, kho hàng, tài chính',
        level: 'full',
        badge: 'Được phép',
      },
      {
        name: 'Bán hàng tại quầy & quản lý kho',
        detail: 'Mở khi có quyền hạn vận hành tương ứng tại đơn vị hoặc điểm kinh doanh',
        level: 'view',
        badge: 'Theo quyền hạn',
      },
      {
        name: 'Tài chính & đối chiếu chứng từ',
        detail: 'Kích hoạt khi có tài khoản tiền mặt hoặc ngân hàng đang hoạt động và quyền phù hợp',
        level: 'view',
        badge: 'Theo quyền hạn',
      },
    ],
  },
  {
    key: 'location_manager',
    title: 'Quản lý điểm bán',
    workplace: 'Điểm kinh doanh Quận 1',
    summary:
      'Phụ trách vận hành hằng ngày tại điểm kinh doanh được phân công, không xem chéo dữ liệu của điểm khác.',
    permissions: [
      {
        name: 'Quản lý bán hàng tại điểm kinh doanh',
        detail: 'Theo dõi đơn hàng, ca bán hàng và xử lý nghiệp vụ tại quầy',
        level: 'full',
        badge: 'Trong điểm bán',
      },
      {
        name: 'Quản lý nhập, xuất và kiểm kê kho',
        detail: 'Tạo phiếu nhập, phiếu xuất và kiểm tra số lượng tồn tại điểm phụ trách',
        level: 'full',
        badge: 'Trong điểm bán',
      },
      {
        name: 'Xem tổng hợp doanh thu theo ca',
        detail: 'Theo dõi kết quả bán hàng của riêng điểm kinh doanh được giao',
        level: 'view',
        badge: 'Chỉ xem',
      },
      {
        name: 'Thay đổi cấu trúc toàn hệ thống',
        detail: 'Không thuộc phạm vi công việc của quản lý điểm bán',
        level: 'none',
        badge: 'Không cấp quyền',
      },
    ],
  },
  {
    key: 'cashier',
    title: 'Thu ngân',
    workplace: 'Quầy bán hàng · Điểm Quận 1',
    summary:
      'Tập trung tiếp đón khách, tạo đơn hàng và ghi nhận thanh toán trong ca làm việc của mình.',
    permissions: [
      {
        name: 'Tạo đơn và thanh toán tại quầy',
        detail: 'Thực hiện bán hàng khi được cấp quyền vận hành quầy bán',
        level: 'full',
        badge: 'Tại quầy',
      },
      {
        name: 'Tra cứu nhanh số lượng hàng còn lại',
        detail: 'Xem nhanh mặt hàng còn hay sắp hết để tư vấn khách hàng',
        level: 'view',
        badge: 'Chỉ xem',
      },
      {
        name: 'Tổng hợp giao dịch trong ca hiện tại',
        detail: 'Đối chiếu tiền thu vào cuối ca làm việc',
        level: 'view',
        badge: 'Theo ca',
      },
      {
        name: 'Sửa danh mục hệ thống hoặc sổ thu chi tổng',
        detail: 'Không thuộc phạm vi truy cập của thu ngân',
        level: 'none',
        badge: 'Không cấp quyền',
      },
    ],
  },
  {
    key: 'accountant',
    title: 'Kế toán',
    workplace: 'Đơn vị kinh doanh bán lẻ',
    summary:
      'Đối chiếu chứng từ bán hàng, phiếu kho và theo dõi sổ thu chi theo đúng phạm vi được ủy quyền.',
    permissions: [
      {
        name: 'Theo dõi sổ thu chi & báo cáo tài chính',
        detail: 'Ghi nhận khoản thu chi và tổng hợp số liệu phục vụ rà soát kỳ kế toán',
        level: 'full',
        badge: 'Theo quyền hạn',
      },
      {
        name: 'Tra cứu hóa đơn & lịch sử bán hàng',
        detail: 'Đối chiếu giao dịch phát sinh tại các điểm kinh doanh trực thuộc',
        level: 'view',
        badge: 'Tra cứu',
      },
      {
        name: 'Đối chiếu phiếu nhập kho và xuất kho',
        detail: 'Kiểm tra chênh lệch tồn kho và giá trị hàng hóa cuối kỳ',
        level: 'view',
        badge: 'Đối chiếu',
      },
      {
        name: 'Phân quyền nhân sự toàn hệ thống',
        detail: 'Không thuộc phạm vi truy cập của vai trò kế toán',
        level: 'none',
        badge: 'Không cấp quyền',
      },
    ],
  },
];

export const DEMO_AI_CITATIONS: readonly DemoAiCitation[] = [
  {
    id: 'c1',
    label: '[1] Sổ tồn kho Điểm Quận 1',
    preview:
      'Dữ liệu tham khảo (minh họa): Có 2 mặt hàng sắp hết tại Điểm Quận 1 cần ưu tiên kiểm tra khi nhập hàng đầu tuần.',
  },
  {
    id: 'c2',
    label: '[2] Hướng dẫn kiểm kê định kỳ',
    preview:
      'Tài liệu hướng dẫn (minh họa): Đối chiếu phiếu nhập hàng và phiếu xuất hàng trước khi chốt tồn kho cuối tháng.',
  },
  {
    id: 'c3',
    label: '[3] Ghi chú rà soát chứng từ',
    preview:
      'Ghi chú nghiệp vụ (minh họa): Kiểm tra lại bảng tổng hợp doanh thu và chứng từ bán hàng trước khi lập hồ sơ kê khai thuế.',
  },
];
