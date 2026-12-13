import {
  StaffMember,
  StoreStaffGroup,
  StaffingRequest,
  DisciplinaryAction,
  PromotionRequest,
  MerchantMemberResponse,
  MerchantMemberQueryParams,
} from '../../../../../core/services/merchants/staff-management.service';
import { PageResult } from '../../../../../core/models/pagination.model';

/**
 * Fixture dữ liệu mẫu Merchant Members theo chuẩn Backend Contract:
 * com.posadvance.platform.merchant.internal.dto.membership.MerchantMemberResponse
 */
export const DEMO_MERCHANT_MEMBERS: MerchantMemberResponse[] = [
  {
    membershipId: 'mem-001',
    firstName: 'Mai',
    lastName: 'Trần Thị',
    email: 'mai.tran@posadvance.vn',
    phone: '0908 123 456',
    status: 'ACTIVE',
    membershipType: 'STORE_MANAGER',
    joinedAt: '2025-06-15T08:30:00',
    stores: [
      {
        storeId: 'store-02',
        storeName: 'Chi nhánh Thủ Đức',
        storeAddress: '58 Võ Văn Ngân, Phường Linh Chiểu, TP. Thủ Đức',
        storePhone: '028 1234 5678',
        effectiveFrom: '2025-06-15T08:30:00',
      },
    ],
  },
  {
    membershipId: 'mem-002',
    firstName: 'Cường',
    lastName: 'Lê Văn',
    email: 'cuong.le@posadvance.vn',
    phone: '0912 345 678',
    status: 'ACTIVE',
    membershipType: 'CASHIER',
    joinedAt: '2025-09-01T09:00:00',
    stores: [
      {
        storeId: 'store-02',
        storeName: 'Chi nhánh Thủ Đức',
        storeAddress: '58 Võ Văn Ngân, Phường Linh Chiểu, TP. Thủ Đức',
        storePhone: '028 1234 5678',
        effectiveFrom: '2025-09-01T09:00:00',
      },
    ],
  },
  {
    membershipId: 'mem-003',
    firstName: 'Yến',
    lastName: 'Hoàng Kim',
    email: 'yen.hoang@posadvance.vn',
    phone: '0987 654 321',
    status: 'ACTIVE',
    membershipType: 'INVENTORY_STAFF',
    joinedAt: '2025-10-12T08:00:00',
    stores: [
      {
        storeId: 'store-02',
        storeName: 'Chi nhánh Thủ Đức',
        storeAddress: '58 Võ Văn Ngân, Phường Linh Chiểu, TP. Thủ Đức',
        storePhone: '028 1234 5678',
        effectiveFrom: '2025-10-12T08:00:00',
      },
    ],
  },
  {
    membershipId: 'mem-004',
    firstName: 'Bảo',
    lastName: 'Đỗ Quốc',
    email: 'bao.do@posadvance.vn',
    phone: '0933 221 144',
    status: 'SUSPENDED',
    membershipType: 'CASHIER',
    joinedAt: '2025-11-20T14:15:00',
    stores: [
      {
        storeId: 'store-02',
        storeName: 'Chi nhánh Thủ Đức',
        storeAddress: '58 Võ Văn Ngân, Phường Linh Chiểu, TP. Thủ Đức',
        storePhone: '028 1234 5678',
        effectiveFrom: '2025-11-20T14:15:00',
      },
    ],
  },
  {
    membershipId: 'mem-005',
    firstName: 'An',
    lastName: 'Nguyễn Văn',
    email: 'an.nguyen@posadvance.vn',
    phone: '0903 998 877',
    status: 'ACTIVE',
    membershipType: 'STORE_MANAGER',
    joinedAt: '2025-03-01T07:30:00',
    stores: [
      {
        storeId: 'store-01',
        storeName: 'Cửa hàng Trung tâm Quận 1',
        storeAddress: '124 Nguyễn Huệ, Phường Bến Nghé, Quận 1, TP. Hồ Chí Minh',
        storePhone: '028 8765 4321',
        effectiveFrom: '2025-03-01T07:30:00',
      },
      {
        storeId: 'store-02',
        storeName: 'Chi nhánh Thủ Đức',
        storeAddress: '58 Võ Văn Ngân, Phường Linh Chiểu, TP. Thủ Đức',
        storePhone: '028 1234 5678',
        effectiveFrom: '2025-06-01T08:00:00',
      },
    ],
  },
  {
    membershipId: 'mem-006',
    firstName: 'Linh',
    lastName: 'Phan Thùy',
    email: 'linh.phan@posadvance.vn',
    phone: '0977 443 322',
    status: 'ACTIVE',
    membershipType: 'CASHIER',
    joinedAt: '2025-05-10T10:00:00',
    stores: [
      {
        storeId: 'store-01',
        storeName: 'Cửa hàng Trung tâm Quận 1',
        storeAddress: '124 Nguyễn Huệ, Phường Bến Nghé, Quận 1, TP. Hồ Chí Minh',
        storePhone: '028 8765 4321',
        effectiveFrom: '2025-05-10T10:00:00',
      },
    ],
  },
  {
    membershipId: 'mem-007',
    firstName: 'Thịnh',
    lastName: 'Vũ Đức',
    email: 'thinh.vu@posadvance.vn',
    phone: '0944 556 677',
    status: 'TERMINATED',
    membershipType: 'STAFF',
    joinedAt: '2025-04-01T08:00:00',
    stores: [
      {
        storeId: 'store-02',
        storeName: 'Chi nhánh Thủ Đức',
        storeAddress: '58 Võ Văn Ngân, Phường Linh Chiểu, TP. Thủ Đức',
        storePhone: '028 1234 5678',
        effectiveFrom: '2025-04-01T08:00:00',
        effectiveTo: '2025-10-30T17:00:00',
      },
    ],
  },
  {
    membershipId: 'mem-008',
    firstName: 'Hoa',
    lastName: 'Đặng Quỳnh',
    email: 'hoa.dang@posadvance.vn',
    phone: '0966 112 233',
    status: 'ACTIVE',
    membershipType: 'ACCOUNTANT',
    joinedAt: '2025-07-20T08:30:00',
    stores: [
      {
        storeId: 'store-01',
        storeName: 'Cửa hàng Trung tâm Quận 1',
        storeAddress: '124 Nguyễn Huệ, Phường Bến Nghé, Quận 1, TP. Hồ Chí Minh',
        storePhone: '028 8765 4321',
        effectiveFrom: '2025-07-20T08:30:00',
      },
    ],
  },
  {
    membershipId: 'mem-009',
    firstName: 'Khoa',
    lastName: 'Phạm Đăng',
    email: 'khoa.pham@posadvance.vn',
    phone: '0911 889 900',
    status: 'ACTIVE',
    membershipType: 'INVENTORY_STAFF',
    joinedAt: '2025-08-15T09:15:00',
    stores: [
      {
        storeId: 'store-01',
        storeName: 'Cửa hàng Trung tâm Quận 1',
        storeAddress: '124 Nguyễn Huệ, Phường Bến Nghé, Quận 1, TP. Hồ Chí Minh',
        storePhone: '028 8765 4321',
        effectiveFrom: '2025-08-15T09:15:00',
      },
    ],
  },
  {
    membershipId: 'mem-010',
    firstName: 'Huy',
    lastName: 'Bùi Gia',
    email: 'huy.bui@posadvance.vn',
    phone: '0938 776 655',
    status: 'ACTIVE',
    membershipType: 'CASHIER',
    joinedAt: '2025-10-01T08:00:00',
    stores: [
      {
        storeId: 'store-02',
        storeName: 'Chi nhánh Thủ Đức',
        storeAddress: '58 Võ Văn Ngân, Phường Linh Chiểu, TP. Thủ Đức',
        storePhone: '028 1234 5678',
        effectiveFrom: '2025-10-01T08:00:00',
      },
    ],
  },
  {
    membershipId: 'mem-011',
    firstName: 'Hương',
    lastName: 'Ngô Thu',
    email: 'huong.ngo@posadvance.vn',
    phone: '0909 445 566',
    status: 'SUSPENDED',
    membershipType: 'STAFF',
    joinedAt: '2025-11-05T09:00:00',
    stores: [
      {
        storeId: 'store-01',
        storeName: 'Cửa hàng Trung tâm Quận 1',
        storeAddress: '124 Nguyễn Huệ, Phường Bến Nghé, Quận 1, TP. Hồ Chí Minh',
        storePhone: '028 8765 4321',
        effectiveFrom: '2025-11-05T09:00:00',
      },
    ],
  },
  {
    membershipId: 'mem-012',
    firstName: 'Tùng',
    lastName: 'Lý Thanh',
    email: 'tung.ly@posadvance.vn',
    phone: '0988 223 344',
    status: 'ACTIVE',
    membershipType: 'STAFF',
    joinedAt: '2025-12-01T08:45:00',
    stores: [
      {
        storeId: 'store-02',
        storeName: 'Chi nhánh Thủ Đức',
        storeAddress: '58 Võ Văn Ngân, Phường Linh Chiểu, TP. Thủ Đức',
        storePhone: '028 1234 5678',
        effectiveFrom: '2025-12-01T08:45:00',
      },
    ],
  },
];

/**
 * Hàm lọc và phân trang Typed Mock Fixtures mô phỏng hành vi của Backend API
 * Dùng cho UI local demo và test resilience khi backend offline
 */
export function filterMockMerchantMembers(
  params: MerchantMemberQueryParams = {},
): PageResult<MerchantMemberResponse> {
  let list = [...DEMO_MERCHANT_MEMBERS];

  // 1. Lọc theo từ khóa keyword (tìm kiếm trong firstName, lastName, email, phone, storeName)
  if (params.keyword && params.keyword.trim()) {
    const q = params.keyword.trim().toLowerCase();
    list = list.filter((m) => {
      const fullName = `${m.lastName} ${m.firstName}`.toLowerCase();
      const matchName = fullName.includes(q) || m.firstName.toLowerCase().includes(q) || m.lastName.toLowerCase().includes(q);
      const matchEmail = m.email.toLowerCase().includes(q);
      const matchPhone = m.phone.includes(q);
      const matchStore = m.stores?.some((s) => s.storeName.toLowerCase().includes(q) || (s.storePhone && s.storePhone.includes(q)));
      return matchName || matchEmail || matchPhone || matchStore;
    });
  }

  // 2. Lọc theo vai trò membershipType
  if (params.membershipType && params.membershipType !== 'ALL') {
    list = list.filter((m) => m.membershipType === params.membershipType);
  }

  // 3. Lọc theo trạng thái status
  if (params.status && params.status !== 'ALL') {
    list = list.filter((m) => m.status === params.status);
  }

  // 4. Sắp xếp
  const sortParam = params.sort || 'joinedAt,asc';
  const [prop, dir] = sortParam.split(',');
  const isDesc = dir?.toLowerCase() === 'desc';

  list.sort((a, b) => {
    let valA = '';
    let valB = '';
    if (prop === 'joinedAt') {
      valA = a.joinedAt || '';
      valB = b.joinedAt || '';
    } else {
      valA = a.joinedAt || '';
      valB = b.joinedAt || '';
    }
    const comparison = valA.localeCompare(valB);
    return isDesc ? -comparison : comparison;
  });

  // 5. Phân trang
  const page = Math.max(0, params.page || 0);
  const size = Math.max(1, params.size || 10);
  const totalElements = list.length;
  const totalPages = Math.ceil(totalElements / size) || 1;
  const start = page * size;
  const items = list.slice(start, start + size);

  return {
    items,
    totalElements,
    page,
    size,
    totalPages,
  };
}

/**
 * Fixture dữ liệu mẫu Staff Management cho các tab phụ trợ
 */
export const DEMO_STAFF_MEMBERS: StaffMember[] = [
  {
    id: 'staff-01',
    fullName: 'Trần Thị Mai',
    phone: '0908 123 456',
    email: 'mai.tran@posadvance.vn',
    businessRole: 'STORE_MANAGER',
    storeId: 'store-02',
    storeName: 'Chi nhánh Thủ Đức',
    status: 'ACTIVE',
    joinedDate: '2025-06-15',
    incidentCount: 0,
  },
  {
    id: 'staff-02',
    fullName: 'Lê Văn Cường',
    phone: '0912 345 678',
    email: 'cuong.le@posadvance.vn',
    businessRole: 'CASHIER',
    storeId: 'store-02',
    storeName: 'Chi nhánh Thủ Đức',
    status: 'ACTIVE',
    joinedDate: '2025-09-01',
    incidentCount: 0,
  },
  {
    id: 'staff-03',
    fullName: 'Hoàng Kim Yến',
    phone: '0987 654 321',
    email: 'yen.hoang@posadvance.vn',
    businessRole: 'INVENTORY_STAFF',
    storeId: 'store-02',
    storeName: 'Chi nhánh Thủ Đức',
    status: 'ACTIVE',
    joinedDate: '2025-10-12',
    incidentCount: 0,
  },
  {
    id: 'staff-04',
    fullName: 'Đỗ Quốc Bảo',
    phone: '0933 221 144',
    email: 'bao.do@posadvance.vn',
    businessRole: 'CASHIER',
    storeId: 'store-02',
    storeName: 'Chi nhánh Thủ Đức',
    status: 'SUSPENDED',
    joinedDate: '2025-11-20',
    incidentCount: 1,
  },
  {
    id: 'staff-05',
    fullName: 'Nguyễn Văn An',
    phone: '0903 998 877',
    email: 'an.nguyen@posadvance.vn',
    businessRole: 'STORE_MANAGER',
    storeId: 'store-01',
    storeName: 'Cửa hàng Trung tâm Quận 1',
    status: 'ACTIVE',
    joinedDate: '2025-03-01',
    incidentCount: 0,
  },
  {
    id: 'staff-06',
    fullName: 'Phan Thùy Linh',
    phone: '0977 443 322',
    email: 'linh.phan@posadvance.vn',
    businessRole: 'CASHIER',
    storeId: 'store-01',
    storeName: 'Cửa hàng Trung tâm Quận 1',
    status: 'ACTIVE',
    joinedDate: '2025-05-10',
    incidentCount: 0,
  },
  {
    id: 'staff-07',
    fullName: 'Vũ Đức Thịnh',
    phone: '0944 556 677',
    email: 'thinh.vu@posadvance.vn',
    businessRole: 'CASHIER',
    storeId: 'store-02',
    storeName: 'Chi nhánh Thủ Đức',
    status: 'TERMINATED',
    joinedDate: '2025-04-01',
    incidentCount: 2,
  },
];

export const DEMO_STORE_STAFF_GROUPS: StoreStaffGroup[] = [
  {
    storeId: 'store-02',
    storeName: 'Chi nhánh Thủ Đức',
    address: '58 Võ Văn Ngân, Phường Linh Chiểu, TP. Thủ Đức',
    totalStaff: 12,
    activeStaff: 9,
    suspendedStaff: 2,
    terminatedStaff: 1,
    staffList: DEMO_STAFF_MEMBERS.filter((s) => s.storeId === 'store-02'),
  },
  {
    storeId: 'store-01',
    storeName: 'Cửa hàng Trung tâm Quận 1',
    address: '124 Nguyễn Huệ, Phường Bến Nghé, Quận 1, TP. Hồ Chí Minh',
    totalStaff: 14,
    activeStaff: 12,
    suspendedStaff: 1,
    terminatedStaff: 1,
    staffList: DEMO_STAFF_MEMBERS.filter((s) => s.storeId === 'store-01'),
  },
];

export const DEMO_STAFFING_REQUESTS: StaffingRequest[] = [
  {
    requestId: 'REQ-2026-001',
    storeId: 'store-02',
    storeName: 'Chi nhánh Thủ Đức',
    requestedBy: 'Trần Thị Mai (Store Manager)',
    requestedRole: 'CASHIER',
    quantity: 2,
    reason: 'Chuẩn bị mở rộng thêm 2 quầy thanh toán tự động cho đợt cao điểm khuyến mãi quý 2.',
    requestType: 'NEW_HIRE',
    status: 'PENDING',
    createdAt: '2026-10-12 09:30',
  },
  {
    requestId: 'REQ-2026-002',
    storeId: 'store-01',
    storeName: 'Cửa hàng Trung tâm Quận 1',
    requestedBy: 'Nguyễn Văn An (Store Manager)',
    requestedRole: 'INVENTORY_STAFF',
    quantity: 1,
    reason: 'Đề xuất tiếp nhận điều chuyển nhân viên từ Chi nhánh Thủ Đức sang hỗ trợ nhập hàng.',
    requestType: 'INTERNAL_TRANSFER',
    status: 'PENDING',
    targetStaffName: 'Hoàng Kim Yến',
    createdAt: '2026-10-13 14:15',
  },
  {
    requestId: 'REQ-2026-003',
    storeId: 'store-02',
    storeName: 'Chi nhánh Thủ Đức',
    requestedBy: 'Trần Thị Mai (Store Manager)',
    requestedRole: 'CASHIER',
    quantity: 1,
    reason: 'Bổ sung thu ngân ca tối sau khi nhân viên Vũ Đức Thịnh nghỉ việc.',
    requestType: 'NEW_HIRE',
    status: 'APPROVED',
    createdAt: '2026-10-05 10:00',
    reviewedBy: 'Chủ Merchant',
    reviewedAt: '2026-10-06 11:20',
  },
];

export const DEMO_DISCIPLINARY_ACTIONS: DisciplinaryAction[] = [
  {
    id: 'DISC-01',
    staffId: 'staff-04',
    staffName: 'Đỗ Quốc Bảo',
    storeName: 'Chi nhánh Thủ Đức',
    incidentType: 'WARNING',
    reason: 'Không đối soát biên lai tiền mặt cuối ca gây chênh lệch quỹ 150.000 đ.',
    status: 'PENDING_REVIEW',
    proposedBy: 'Trần Thị Mai (Store Manager)',
    createdAt: '2026-10-11',
  },
];

export const DEMO_PROMOTION_REQUESTS: PromotionRequest[] = [
  {
    id: 'PROM-01',
    staffId: 'staff-02',
    staffName: 'Lê Văn Cường',
    storeName: 'Chi nhánh Thủ Đức',
    currentRole: 'CASHIER',
    proposedRole: 'STORE_MANAGER',
    reason: 'Đạt thành tích 100% ca làm việc chuẩn xác đối soát VietQR, kỹ năng quản lý nhóm tốt.',
    achievement: 'Đạt danh hiệu Thu ngân xuất sắc quý 1/2026, đào tạo 3 nhân viên mới.',
    status: 'PENDING_REVIEW',
    proposedBy: 'Trần Thị Mai (Store Manager)',
    createdAt: '2026-10-10',
  },
];
