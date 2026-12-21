import { AuthorizationPolicy } from '../../../core/authorization/authorization.model';
import { PERMISSIONS as P, POS_ACCESS_POLICY, POS_NEW_ACCESS_POLICY } from '../../../core/authorization/permissions';
import { ScopeMode } from '../../../shared/interfaces/scope-mode.interface';

export interface NavItem {
  id: string;
  label: string;
  icon: string;
  route?: string;
  requiredRoles?: string[];
  access?: AuthorizationPolicy;
  hidden?: boolean;
  isDivider?: boolean;
  keywords?: string;
  children?: NavItem[];
}

export interface CommandPaletteItem {
  id: string;
  title: string;
  category: string;
  route: string;
  icon: string;
  keywords: string;
}

export interface BreadcrumbInfo {
  module: string;
  title: string;
}

// ==========================================
// WORKSPACE CONTEXT CONFIGURATION
// ==========================================

export type ResolvedContext = Exclude<ScopeMode, 'UNRESOLVED'>;

const CONTEXTS = {
  ALL: ['GROUP', 'MERCHANT', 'STORE'],
  MANAGEMENT: ['GROUP', 'MERCHANT'],
  OPERATION: ['MERCHANT', 'STORE'],
  BUSINESS: ['GROUP'],
  MERCHANT: ['MERCHANT'],
  STORE: ['STORE'],
} satisfies Record<string, ResolvedContext[]>;

function isResolvedContext(mode: ScopeMode | undefined): mode is ResolvedContext {
  return mode === 'GROUP' || mode === 'MERCHANT' || mode === 'STORE';
}

function hasContextAccess(
  contexts: readonly ScopeMode[] | undefined,
  contextType: ScopeMode | undefined,
): boolean {
  if (!isResolvedContext(contextType)) {
    return false;
  }

  if (!contexts || contexts.length === 0) {
    return true;
  }

  return contexts.includes(contextType);
}

function normalizeRoute(url: string): string {
  return url.split(/[?#]/)[0].replace(/\/+$/, '');
}

// ==========================================
// POSADVANCE NAVIGATION
// ==========================================

export const POS_ADVANCE_NAVIGATION: NavItem[] = [
  {
    id: 'workspace-home',
    label: 'Không gian làm việc',
    icon: 'matDashboardCustomizeOutline',
    route: '/dashboard/workspace',
    access: {
      contexts: CONTEXTS.ALL,
    },
    keywords: 'khong gian lam viec workspace home trang chu thao tac nhanh',
  },
  {
    id: 'ai-assistant',
    label: 'Trợ lý AI',
    icon: 'heroBookOpenMini',
    route: '/dashboard/ai-assistant',
    access: {
      contexts: CONTEXTS.OPERATION,
      view: 'AI_ASSISTANT',
    },
  },
  // ==========================================
  // BUSINESS WORKSPACE
  // ==========================================
  {
    id: 'business',
    label: 'Tổng quan doanh nghiệp',
    icon: 'heroBuildingLibraryMini',
    route: '/dashboard/business',
    access: {
      contexts: CONTEXTS.BUSINESS,
      // BUSINESS_OVERVIEW chưa seed trong catalogue BE nên không bao giờ
      // hiển thị; dùng view GROUP_WORKSPACE backend đã công bố cho actor
      // GROUP có GROUP_DIRECTORY (cùng lớp projection với capabilities).
      view: 'GROUP_WORKSPACE',
    },
    keywords: 'business doanh nghiep cua hang workspace danh ba thong ke kpi',
  },

  {
    id: 'group-capabilities',
    label: 'Cấu hình phân hệ hệ thống',
    icon: 'heroCog6ToothMini',
    route: '/dashboard/group/capabilities',
    access: {
      contexts: CONTEXTS.MANAGEMENT,
      view: 'GROUP_WORKSPACE',
      viewAction: 'EDIT_CAPABILITY_SELECTION',
    },
    keywords: 'group capability phan he cau hinh he thong sales inventory finance accounting',
  },

  // ==========================================
  // SHARED / HIDDEN UTILITY ROUTES
  // ==========================================
  {
    id: 'order-detail',
    label: 'Chi tiết đơn hàng',
    icon: 'heroClipboardDocumentListMini',
    route: '/dashboard/orders/detail',
    hidden: true,
    access: {
      contexts: CONTEXTS.ALL,
      anyOf: [P.ORDER.DIRECTORY, P.ORDER.READ_OWN, P.ORDER.READ_STORE],
    },
  },
  {
    // 6B-1a: màn bán hàng mới ẩn khỏi menu chính, vào thẳng /dashboard/pos
    // để kiểm tra; chỉ tráo menu sau khi 6B-1c thanh toán xanh.
    id: 'pos-new',
    label: 'Bán hàng mới',
    icon: 'heroShoppingBagMini',
    route: '/dashboard/pos',
    hidden: true,
    access: POS_NEW_ACCESS_POLICY,
  },
  {
    id: 'payos-config',
    label: 'Cấu hình PayOS',
    icon: 'heroCog6ToothMini',
    route: '/dashboard/settlements/config',
    hidden: true,
    access: {
      contexts: CONTEXTS.MERCHANT,
      ownerOnly: true,
      allOf: [P.FINANCE.PAYMENT_CONFIGURATION],
    },
  },

  // ==========================================
  // WORKSPACE OVERVIEW
  // ==========================================
  {
    id: 'overview',
    label: 'Tổng quan hoạt động',
    icon: 'heroChartBarMini',
    route: '/dashboard/overview',
    access: {
      contexts: CONTEXTS.MERCHANT,
      view: 'MERCHANT_OVERVIEW',
    },
    keywords: 'tong quan tai chinh doanh thu chi phi tien mat so du dashboard bao cao',
  },
  {
    id: 'store-overview',
    label: 'Tổng quan cửa hàng',
    icon: 'heroChartBarMini',
    route: '/dashboard/overview',
    access: {
      contexts: CONTEXTS.STORE,
      view: 'STORE_OVERVIEW',
    },
  },
  {
    id: 'work-queue',
    label: 'Việc cần xử lý',
    icon: 'heroClipboardDocumentListMini',
    route: '/dashboard/work-queue',
    access: {
      contexts: CONTEXTS.ALL,
      allOf: [P.WORKSPACE.WORK_QUEUE],
    },
    keywords: 'cong viec hang doi phe duyet task cho xu ly doi tra hoan tien nhap kho',
  },

  // ==========================================
  // ORDER & POS
  // ==========================================
  {
    id: 'orders',
    label: 'Bán Hàng & Đơn Hàng',
    icon: 'heroShoppingBagMini',
    access: {
      contexts: CONTEXTS.ALL,
    },
    children: [
      {
        id: 'create-order',
        label: 'Tạo Đơn Hàng (POS)',
        icon: 'heroPlusCircleMini',
        route: '/dashboard/orders/create',
        access: POS_ACCESS_POLICY,
        keywords: 'tao don moi ban hang pos pos counter thu ngan tinh tien quet ma',
      },
      {
        id: 'order-list',
        label: 'Danh sách Đơn Hàng',
        icon: 'heroClipboardDocumentListMini',
        route: '/dashboard/orders/list',
        access: {
          contexts: CONTEXTS.ALL,
          anyOf: [P.ORDER.DIRECTORY, P.ORDER.READ_OWN, P.ORDER.READ_STORE],
        },
        keywords: 'don hang hoa don ban hang khach hang lich su don',
      },
      {
        id: 'order-cancel',
        label: 'Hủy đơn hàng',
        icon: 'heroArrowUturnLeftMini',
        route: '/dashboard/orders/cancel',
        access: {
          contexts: CONTEXTS.OPERATION,
          allOf: [P.ORDER.DIRECTORY, P.ORDER.CANCELLATION],
        },
        keywords: 'huy don tra hang doi tra hoan tien refund',
      },
      {
        id: 'sales-returns',
        label: 'Quản lý Đổi trả & Hoàn tiền',
        icon: 'heroArrowUturnLeftMini',
        route: '/dashboard/orders/returns',
        access: {
          contexts: CONTEXTS.OPERATION,
          anyOf: [
            P.ORDER.DIRECTORY,
            P.ORDER.RETURN_REQUEST,
            P.ORDER.RETURN_INSPECTION,
            P.ORDER.RETURN_APPROVAL,
            P.FINANCE.REFUND_HISTORY,
            P.FINANCE.REFUND_APPROVAL,
            P.FINANCE.REFUND_DISBURSEMENT,
          ],
        },
        keywords: 'doi tra hoan tien refund sales return quan ly phe duyet tra hang',
      },
      {
        id: 'transactions',
        label: 'Lịch sử giao dịch POS',
        icon: 'heroClockMini',
        route: '/dashboard/transactions',
        access: {
          contexts: CONTEXTS.ALL,
          allOf: [P.FINANCE.PAYMENT_DIRECTORY],
        },
        keywords: 'giao dich pos quet ma vietqr thanh toan the',
      },
    ],
  },

  // ==========================================
  // PRODUCT & CATEGORY
  // ==========================================
  {
    id: 'products',
    label: 'Sản Phẩm & Danh Mục',
    icon: 'heroCubeMini',
    access: {
      contexts: CONTEXTS.ALL,
    },
    children: [
      {
        id: 'categories',
        label: 'Quản lý Danh mục',
        icon: 'heroTagMini',
        route: '/dashboard/products/categories',
        access: {
          contexts: CONTEXTS.ALL,
          anyOf: [P.CATEGORY.CATALOG, P.CATEGORY.MANAGEMENT, P.CATEGORY.ADOPTION],
        },
        keywords: 'danh muc phan loai nganh hang category tree',
      },
      {
        id: 'category-templates',
        label: 'Danh mục mẫu',
        icon: 'heroTagMini',
        route: '/dashboard/products/category-templates',
        access: {
          contexts: CONTEXTS.ALL,
          anyOf: [P.CATEGORY.CATALOG, P.CATEGORY.MANAGEMENT, P.CATEGORY.ADOPTION],
        },
        keywords: 'danh muc mau he thong category template system tuy chinh ban sao copy customize',
      },
      {
        id: 'uom-list',
        label: 'Đơn vị tính',
        icon: 'heroScaleMini',
        route: '/dashboard/products/units',
        access: {
          contexts: CONTEXTS.ALL,
          // Khớp 1-1 @RequirePermission đọc GET /api/v1/units/manage
          // (Đợt 3A): UOM_READ/UOM_MANAGE song song legacy đọc unit.
          anyOf: [
            P.UOM.READ,
            P.UOM.MANAGE,
            P.PRODUCT.CATALOG,
            P.PRODUCT.MANAGEMENT,
            P.ORDER.POS_OPERATION,
            P.PRICING.CATALOG,
          ],
        },
        keywords: 'don vi tinh uom kg lit cai thung ket quy doi unit measure',
      },
      {
        id: 'product-list',
        label: 'Danh sách sản phẩm',
        icon: 'heroSquaresPlusMini',
        route: '/dashboard/products/list',
        access: {
          contexts: CONTEXTS.ALL,
          // Khớp 1-1 @RequirePermission đọc GET /api/v1/products
          // Backend 2c: PRODUCT_READ/MANAGE song song legacy.
          anyOf: [
            P.PRODUCT.READ,
            P.PRODUCT.MANAGE,
            P.PRODUCT.CATALOG,
            P.PRODUCT.MANAGEMENT,
          ],
        },
        keywords: 'san pham hang hoa bien the gia ban ton kho sku barcode',
      },
      {
        id: 'product-templates',
        label: 'Sản phẩm mẫu',
        icon: 'heroSquaresPlusMini',
        route: '/dashboard/products/templates',
        access: {
          contexts: CONTEXTS.ALL,
          // Khớp GET /api/v1/products/templates Backend 2c.
          anyOf: [
            P.PRODUCT.READ,
            P.PRODUCT.MANAGE,
            P.PRODUCT.CATALOG,
            P.PRODUCT.MANAGEMENT,
            P.PRODUCT.ADOPTION,
          ],
        },
        keywords: 'mau san pham tham chieu template adopt dung mau',
      },
      {
        id: 'product-pricing',
        label: 'Giá bán',
        icon: 'heroReceiptPercentMini',
        route: '/dashboard/products/pricing',
        access: {
          contexts: CONTEXTS.ALL,
          // Khớp mã quyền đọc Backend: PRICING_READ/MANAGE song
          // song legacy PRICE_CATALOG. Quyền chỉ ghi (base/lịch/
          // bulk) không mở được bảng giá nên không đưa vào menu.
          anyOf: [
            P.PRICING.READ,
            P.PRICING.MANAGE,
            P.PRICING.CATALOG,
          ],
        },
        keywords: 'gia ban bang gia gia ban le',
      },
      {
        id: 'product-promotions',
        label: 'Khuyến mãi',
        icon: 'heroReceiptPercentMini',
        route: '/dashboard/products/promotions',
        access: {
          contexts: CONTEXTS.ALL,
          // Khớp mã quyền đọc Backend 2b: PROMOTION_MANAGE/
          // PROMOTION_READ song song legacy PROMOTION_CATALOG.
          // Hệ Thống/Điểm chỉ đọc, Chuỗi Kinh Doanh quản trị.
          anyOf: [
            P.PRICING.PROMOTION_MANAGE,
            P.PRICING.PROMOTION_READ,
            P.PRICING.PROMOTION_CATALOG,
          ],
        },
        keywords: 'khuyen mai giam gia chuong trinh promotion discount voucher',
      },
    ],
  },

  // ==========================================
  // INVENTORY & STOCK
  // ==========================================
  {
    id: 'inventory',
    label: 'Kho Hàng',
    icon: 'matWarehouse',
    access: {
      contexts: CONTEXTS.ALL,
    },
    children: [
      {
        id: 'inventory-balances',
        label: 'Quản lý kho hàng',
        icon: 'matReceiptLong',
        route: '/dashboard/products/inventory',
        access: {
          contexts: CONTEXTS.ALL,
          anyOf: [P.INVENTORY.OVERVIEW],
        },
        keywords: 'kho hang ton kho so luong xuat nhap lo hang batch kiem ke',
      },
      {
        id: 'inventory-receipt',
        label: 'Nhập kho',
        icon: 'heroArrowDownOnSquareStackMini',
        route: '/dashboard/products/receipt',
        access: {
          contexts: CONTEXTS.OPERATION,
          anyOf: [P.STOCK.RECEIPT_MANAGEMENT, P.STOCK.DOCUMENT_HISTORY],
        },
        keywords: 'nhap kho phieu nhap hang hoa nha cung cap',
      },
      {
        id: 'inventory-transfer',
        label: 'Xuất kho & Điều chuyển',
        icon: 'heroArrowUpOnSquareStackMini',
        route: '/dashboard/products/transfer',
        access: {
          contexts: CONTEXTS.OPERATION,
          anyOf: [
            P.STOCK.DOCUMENT_HISTORY,
            P.STOCK.TRANSFER_MANAGEMENT,
            P.STOCK.TRANSFER_DISPATCH,
            P.STOCK.TRANSFER_RECEIVING,
            P.STOCK.TRANSFER_REVERSAL,
          ],
        },
        keywords: 'xuat kho chuyen kho dieu chuyen hang giua cac store',
      },
      {
        id: 'inventory-issue',
        label: 'Xuất kho',
        icon: 'heroArrowUpOnSquareStackMini',
        route: '/dashboard/products/issue',
        access: {
          contexts: CONTEXTS.OPERATION,
          anyOf: [P.STOCK.ISSUE_MANAGEMENT, P.STOCK.DOCUMENT_HISTORY],
        },
        keywords: 'xuat kho phieu xuat hu hong su dung noi bo tra nha cung cap',
      },
      {
        id: 'inventory-stocktake',
        label: 'Kiểm kê kho',
        icon: 'heroDocumentChartBarMini',
        route: '/dashboard/products/stocktake',
        access: {
          contexts: CONTEXTS.OPERATION,
          anyOf: [P.STOCK.STOCKTAKE_MANAGEMENT, P.STOCK.DOCUMENT_HISTORY],
        },
        keywords: 'kiem ke kho phieu kiem ke chenh lech ton kho thuc te',
      },
      {
        id: 'inventory-lots',
        label: 'Lô hàng',
        icon: 'heroDocumentChartBarMini',
        route: '/dashboard/products/lots',
        access: {
          contexts: CONTEXTS.OPERATION,
          anyOf: [P.INVENTORY.LOT_MANAGEMENT],
        },
        keywords: 'lo hang batch han su dung fefo ton theo lo nha cung cap',
      },
      {
        id: 'store-selling',
        label: 'Cài đặt tại Điểm Kinh Doanh',
        icon: 'heroBanknotesMini',
        route: '/dashboard/products/store-selling',
        access: {
          // Cả ba ngữ cảnh: Hệ Thống chỉ xem lọc Chuỗi con, Chuỗi
          // chỉnh Điểm thuộc mình, Điểm chỉnh của chính mình.
          // Khớp GET store-selling-settings Backend 2c gồm
          // STORE_PRODUCT_OVERRIDE.
          contexts: CONTEXTS.ALL,
          anyOf: [
            P.PRODUCT.READ,
            P.PRODUCT.MANAGE,
            P.PRODUCT.CATALOG,
            P.PRODUCT.MANAGEMENT,
            P.PRODUCT.STORE_READ,
            P.PRODUCT.STORE_OVERRIDE,
          ],
        },
        keywords: 'cai dat diem kinh doanh tat ban hien thi pos thu tu ghi chu store selling',
      },
      {
        id: 'inventory-daily-close',
        label: 'Chốt sổ cuối ngày',
        icon: 'heroDocumentChartBarMini',
        route: '/dashboard/products/daily-close',
        access: {
          contexts: CONTEXTS.OPERATION,
          anyOf: ['INVENTORY_ADJUST'],
        },
        keywords: 'chot so cuoi ngay khoa so kho bien ban chot ngay',
      },
      {
        id: 'import-reports',
        label: 'Lịch sử & Báo cáo nhập',
        icon: 'heroDocumentChartBarMini',
        route: '/dashboard/products/import-reports',
        access: {
          contexts: CONTEXTS.MANAGEMENT,
          allOf: [P.STOCK.DOCUMENT_HISTORY],
        },
        keywords: 'nhap kho bao cao phieu nhap thong ke nhap hang',
      },
    ],
  },

  // ==========================================
  // FINANCE & PAYMENT
  // ==========================================
  {
    id: 'settlements',
    label: 'Tài Chính & Thanh Toán',
    icon: 'heroBanknotesMini',
    access: {
      contexts: CONTEXTS.ALL,
    },
    children: [
      {
        id: 'cash-shifts',
        label: 'Ca của tôi / Kiểm tiền',
        icon: 'heroClockMini',
        route: '/dashboard/settlements/cash-shifts',
        access: {
          contexts: CONTEXTS.STORE,
          anyOf: [
            P.FINANCE.CASH_SHIFT_OPERATION,
            P.FINANCE.CASH_SHIFT_MANAGEMENT,
            P.FINANCE.CASH_SHIFT_RECONCILIATION,
            P.FINANCE.CASH_SHIFT_APPROVAL,
          ],
        },
        keywords: 'cashier ca kiem tien chot ca chenh lech tien mat',
      },
      {
        id: 'money-overview',
        label: 'Tổng quan dòng tiền',
        icon: 'heroArrowTrendingUpMini',
        route: '/dashboard/settlements/overview',
        access: {
          contexts: CONTEXTS.MANAGEMENT,
          allOf: [P.FINANCE.CASH_FLOW_REPORT],
        },
        keywords: 'tai chinh dong tien doi soat ngan hang tien vao tien ra',
      },
      {
        id: 'money-accounts',
        label: 'Tài khoản tiền',
        icon: 'heroBanknotesMini',
        route: '/dashboard/settlements/money-accounts',
        access: {
          contexts: CONTEXTS.MANAGEMENT,
          allOf: [P.FINANCE.PAYMENT_DIRECTORY],
        },
        keywords: 'tai khoan tien quy tien mat ngan hang vi dien tu so quy thu chi',
      },

      {
        id: 'customer-debt',
        label: 'Sổ nợ',
        icon: 'heroBookOpenMini',
        route: '/dashboard/settlements/customer-debt',
        access: {
          contexts: CONTEXTS.MANAGEMENT,
          allOf: [P.FINANCE.PAYMENT_DIRECTORY],
        },
        keywords: 'so no khach hang ghi no tra no cong no fin07',
      },
      {
        id: 'payment-reconciliation',
        label: 'Đối soát thanh toán',
        icon: 'heroBanknotesMini',
        route: '/dashboard/settlements/reconciliation',
        access: {
          contexts: CONTEXTS.ALL,
          allOf: [P.FINANCE.PAYMENT_RECONCILIATION, P.FINANCE.PAYMENT_DIRECTORY],
        },
        keywords: 'doi soat thanh toan ngan hang vietqr payos',
      },
      {
        id: 'bank-account-and-pos',
        label: 'Tài khoản & Thiết bị POS',
        icon: 'heroBuildingLibraryMini',
        route: '/dashboard/settlements/bank-pos',
        access: {
          contexts: CONTEXTS.OPERATION,
          allOf: [P.FINANCE.PAYMENT_CONFIGURATION],
        },
        keywords: 'ngan hang payos vietqr thiet bi pos tai khoan thu huong',
      },
    ],
  },

  // ==========================================
  // ACCOUNTING & TAX
  // ==========================================
  {
    id: 'accounting-tax',
    label: 'Kế Toán & Thuế',
    icon: 'heroScaleMini',
    access: {
      contexts: CONTEXTS.ALL,
    },
    children: [
      {
        id: 'transaction-ledger',
        label: 'Lịch sử giao dịch sổ cái',
        icon: 'heroBookOpenMini',
        route: '/dashboard/settlements/ledger/history',
        access: {
          contexts: CONTEXTS.MANAGEMENT,
          allOf: [P.ACCOUNTING.ACCOUNTING_REPORT],
        },
        keywords: 'so quy so cai ke toan nhat ky thu chi bien dong so du',
      },
      {
        id: 'accounting-journal',
        label: 'Sổ nhật ký kế toán',
        icon: 'heroBookOpenMini',
        route: '/dashboard/accounting/journal',
        access: {
          contexts: CONTEXTS.MANAGEMENT,
          allOf: [P.ACCOUNTING.ACCOUNTING_REPORT],
        },
        keywords: 'ke toan nhat ky but toan so cai he thong tai khoan chart of accounts',
      },
      {
        id: 'posting-obligations',
        label: 'Đối soát nghĩa vụ ghi sổ',
        icon: 'heroBookOpenMini',
        route: '/dashboard/accounting/posting-obligations',
        access: {
          contexts: CONTEXTS.MANAGEMENT,
          allOf: [P.ACCOUNTING.ACCOUNTING_RECONCILIATION],
        },
        keywords: 'ke toan doi soat nghia vu ghi so posting obligation thu lai retry snapshot',
      },
      {
        id: 'posting-mappings',
        label: 'Mapping tài khoản ghi sổ',
        icon: 'heroBookOpenMini',
        route: '/dashboard/accounting/posting-mappings',
        access: {
          contexts: CONTEXTS.MANAGEMENT,
          allOf: [P.ACCOUNTING.ACCOUNTING_LEDGER_MANAGEMENT],
        },
        keywords: 'ke toan mapping tai khoan ghi so phien ban duyet thu hoi phai thu 131',
      },
      {
        id: 'tax-aggregation',
        label: 'Tổng hợp dữ liệu hỗ trợ khai thuế',
        icon: 'heroClipboardDocumentListMini',
        route: '/dashboard/accounting/tax-aggregation',
        access: {
          contexts: CONTEXTS.MANAGEMENT,
          allOf: [P.ACCOUNTING.TAX_REPORT],
        },
        keywords: 'tong hop thue ky khai thue vat gtgt doi soat xuat csv',
      },
      {
        id: 'draft-tax-data',
        label: 'Dữ liệu thuế nháp (TT 99)',
        icon: 'heroClipboardDocumentListMini',
        route: '/dashboard/settlements/draft-tax-data',
        access: {
          contexts: CONTEXTS.MANAGEMENT,
          allOf: [
            P.ACCOUNTING.TAX_REPORT,
            P.ACCOUNTING.TAX_EVIDENCE_VIEW,
            P.ORDER.DIRECTORY,
            P.FINANCE.PAYMENT_DIRECTORY,
          ],
        },
        keywords: 'du lieu thue nhap bang chung ke khai to khai vat gtgt thong tu 99',
      },
      {
        id: 'tax-profiles',
        label: 'Hồ sơ thuế Merchant',
        icon: 'heroClipboardDocumentListMini',
        route: '/dashboard/tax-profiles',
        access: {
          contexts: CONTEXTS.MANAGEMENT,
          allOf: [P.ACCOUNTING.TAX_PROFILE_VIEW],
        },
        keywords: 'ho so thue vat merchant store ma so thue co quan thue',
      },
      {
        id: 'excel-templates',
        label: 'Quản lý mẫu biểu Excel',
        icon: 'heroClipboardDocumentListMini',
        route: '/dashboard/excel-templates',
        access: {
          contexts: CONTEXTS.MANAGEMENT,
          unsupported: true,
        },
        keywords: 'mau excel template phien ban merchant xuat nhap',
      },
      {
        id: 'store-forms',
        label: 'Biểu mẫu Store',
        icon: 'heroClipboardDocumentListMini',
        route: '/dashboard/store-forms',
        access: {
          contexts: CONTEXTS.STORE,
          allOf: [P.FINANCE.FINANCE_EXCEL_RECONCILIATION],
        },
        keywords: 'mau excel store hien han in an chung tu quay',
      },
    ],
  },

  // ==========================================
  // POLICY MANAGEMENT
  // ==========================================
  {
    id: 'policies',
    label: 'Chính sách vận hành',
    icon: 'matSecurityOutline',
    route: '/dashboard/policies',
    access: {
      contexts: CONTEXTS.ALL,
      allOf: [P.POLICY.CATALOG],
    },
    keywords: 'chinh sach policy quy dinh luat rule phan cong assign phe duyet tham so',
  },

  // ==========================================
  // STORE MANAGEMENT
  // ==========================================
  {
    id: 'chain-management',
    label: 'Quản lý Chuỗi Kinh Doanh',
    icon: 'matStorefront',
    route: '/dashboard/chain-management',
    access: {
      contexts: CONTEXTS.BUSINESS,
      allOf: [P.MERCHANT.DIRECTORY],
    },
    keywords: 'chuoi kinh doanh quan ly merchant doanh nghiep tam ngung khoi phuc',
  },
  {
    id: 'stores',
    label: 'Quản lý Cửa Hàng',
    icon: 'matStorefront',
    route: '/dashboard/stores/list',
    access: {
      contexts: CONTEXTS.MANAGEMENT,
      anyOf: [P.STORE.DIRECTORY, P.STORE.MANAGEMENT],
    },
    keywords: 'cua hang chi nhanh store pos dia chi diem ban',
  },

  // ==========================================
  // MEMBERSHIP & AUTHORIZATION
  // ==========================================
  {
    id: 'staff',
    label: 'Nhân Sự & Phân Quyền',
    icon: 'matPerson2',
    access: {
      contexts: CONTEXTS.ALL,
    },
    keywords: 'nhan su nhan vien cashier quan ly staff directory phan quyen',
    children: [
      {
        id: 'staff-directory',
        label: 'Danh bạ nhân viên',
        icon: 'matPerson2',
        route: '/dashboard/staff/directory',
        access: {
          contexts: CONTEXTS.ALL,
          anyOf: [P.STAFF.READ, P.MEMBER.READ, P.MEMBERSHIP.DIRECTORY, P.STAFF.MANAGE, P.MEMBER.MANAGE],
        },
        keywords: 'danh ba nhan vien membership so luong ho so yeu cau nhan su',
      },
      {
        id: 'staff-renewals',
        label: 'Đơn gia hạn',
        icon: 'matPerson2',
        route: '/dashboard/staff/renewals',
        access: {
          contexts: CONTEXTS.ALL,
          anyOf: [P.STAFF.READ, P.MEMBER.READ, P.MEMBERSHIP.DIRECTORY, P.STAFF.MANAGE, P.MEMBER.MANAGE],
        },
        keywords: 'don gia han ky lam viec renewal quan ly duyet',
      },
      {
        id: 'staff-invitations',
        label: 'Lời mời đã gửi',
        icon: 'matPerson2',
        route: '/dashboard/staff/invitations',
        access: {
          contexts: CONTEXTS.ALL,
          // Xem danh sách giữ cùng cổng đọc như danh bạ trước đây;
          // mời/gửi lại/thu hồi vẫn bị Backend + canInvite siết riêng.
          anyOf: [
            P.STAFF.READ, P.MEMBER.READ, P.MEMBERSHIP.DIRECTORY,
            P.STAFF.MANAGE, P.MEMBER.MANAGE, P.MEMBERSHIP.INVITATION,
          ],
        },
        keywords: 'loi moi da gui invitation moi thanh vien gui lai thu hoi',
      },
      {
        id: 'my-renewals',
        label: 'Gia hạn của tôi',
        icon: 'matPerson2',
        route: '/dashboard/staff/my-renewals',
        access: {
          // Hộp thư tự phục vụ: member thường xem/ký đơn của mình, không
          // yêu cầu MEMBERSHIP_DIRECTORY hay quyền quản lý; Backend /me
          // enforce chính chủ, đơn người khác 404 chung.
          contexts: CONTEXTS.ALL,
        },
        keywords: 'gia han ky lam viec renewal ky xac nhan cua toi',
      },
      {
        id: 'role-management',
        label: 'Vai trò & Phân quyền',
        icon: 'matPerson2',
        route: '/dashboard/staff/roles',
        access: {
          // Customer role theo WorkingContext: STORE cũng xem/tạo/sao chép
          // role STORE của chính mình; Backend siết stewardship từng role.
          contexts: CONTEXTS.ALL,
          // Chuyển đổi Commit 1: mã chuẩn mới song song mã cũ; MANAGE bao gồm READ ở backend.
          anyOf: [
            P.AUTHORIZATION.MEMBER_ROLE_READ,
            P.AUTHORIZATION.MEMBER_ROLE_MANAGE,
            P.AUTHORIZATION.ROLE_DIRECTORY,
            P.AUTHORIZATION.ROLE_MANAGEMENT,
          ],
        },
        keywords: 'role permission vai tro phan quyen matrix lich su',
      },
    ],
  },

  // ==========================================
  // KPI & PERFORMANCE
  // ==========================================
  {
    id: 'targets',
    label: 'Quản lý chỉ tiêu',
    icon: 'heroArrowTrendingUpMini',
    route: '/dashboard/targets',
    access: {
      contexts: CONTEXTS.ALL,
      anyOf: [P.KPI.OVERVIEW, P.KPI.MANAGEMENT, P.KPI.ASSIGNMENT, P.KPI.PERFORMANCE_REPORT],
    },
    keywords: 'chi tieu doanh so kpi tien do thuc hien hieu suat cua hang',
  },

  // ==========================================
  // BUSINESS & MERCHANT SETTINGS
  // ==========================================
  {
    id: 'merchant-settings',
    label: 'Cài đặt hồ sơ doanh nghiệp',
    icon: 'heroCog6ToothMini',
    route: '/dashboard/merchant_settings',
    access: {
      contexts: CONTEXTS.MANAGEMENT,
      ownerOnly: true,
      allOf: [P.MERCHANT.CONFIGURATION],
    },
    keywords: 'cai dat ho so doanh nghiep thong tin merchant kyc thue thiet lap cau hinh profile',
  },
];

// ==========================================
// COMMAND PALETTE
// ==========================================

/**
 * Trích xuất CommandPaletteItem từ navigation.
 *
 * Khi sử dụng cho người dùng hiện tại,
 * truyền navigation đã được filterNavigation().
 */
export function buildQuickCommands(
  navItems: readonly NavItem[] = POS_ADVANCE_NAVIGATION,
): CommandPaletteItem[] {
  const commands: CommandPaletteItem[] = [];

  function traverse(items: readonly NavItem[], categoryName: string): void {
    for (const item of items) {
      if (item.hidden || item.isDivider || item.access?.unsupported) {
        continue;
      }

      if (item.route) {
        commands.push({
          id: `cmd-${item.id}`,
          title: item.label,
          category: categoryName || item.label,
          route: item.route,
          icon: item.icon,
          keywords: (item.keywords ? `${item.label} ${item.keywords}` : item.label).toLowerCase(),
        });
      }

      if (item.children?.length) {
        traverse(item.children, categoryName || item.label);
      }
    }
  }

  traverse(navItems, '');

  return commands;
}

/**
 * Danh mục command tĩnh.
 * Không sử dụng trực tiếp làm danh sách đã phân quyền.
 */
export const DASHBOARD_QUICK_COMMANDS: CommandPaletteItem[] =
  buildQuickCommands(POS_ADVANCE_NAVIGATION);

// ==========================================
// BREADCRUMB RESOLUTION
// ==========================================

/**
 * Tìm Breadcrumb theo URL và Workspace Context.
 *
 * Ưu tiên:
 * 1. Exact route.
 * 2. Route cụ thể nhất.
 * 3. Navigation depth.
 *
 * Không fallback sang Workspace Context khác.
 */
export function resolveBreadcrumbsFromNav(
  url: string,
  navItems: readonly NavItem[] = POS_ADVANCE_NAVIGATION,
  contextType?: ScopeMode,
): BreadcrumbInfo {
  const fallback: BreadcrumbInfo = {
    module: 'FINPOS',
    title: 'Khu vực làm việc',
  };

  if (contextType !== undefined && !isResolvedContext(contextType)) {
    return fallback;
  }

  const cleanPath = normalizeRoute(url);

  interface BreadcrumbMatch {
    depth: number;
    module: string;
    title: string;
    exact: boolean;
    length: number;
  }

  type ContextChain = readonly (readonly ScopeMode[])[];

  const matches: BreadcrumbMatch[] = [];

  function traverse(
    items: readonly NavItem[],
    parentLabel: string,
    depth: number,
    parentContexts: ContextChain = [],
  ): void {
    for (const item of items) {
      const contexts = item.access?.contexts;

      const contextChain: ContextChain = contexts?.length
        ? [...parentContexts, contexts]
        : parentContexts;

      if (item.route) {
        const itemRoute = normalizeRoute(item.route);

        const isExact = cleanPath === itemRoute;

        const isPrefix = !isExact && cleanPath.startsWith(`${itemRoute}/`);

        if (isExact || isPrefix) {
          const contextMatches =
            contextType === undefined ||
            contextChain.every((allowedContexts) => hasContextAccess(allowedContexts, contextType));

          if (contextMatches) {
            matches.push({
              depth,
              module: parentLabel || item.label,
              title: item.label,
              exact: isExact,
              length: itemRoute.length,
            });
          }
        }
      }

      if (item.children?.length) {
        traverse(item.children, parentLabel || item.label, depth + 1, contextChain);
      }
    }
  }

  traverse(navItems, '', 1);

  matches.sort(
    (a, b) => Number(b.exact) - Number(a.exact) || b.length - a.length || b.depth - a.depth,
  );

  const bestMatch = matches[0];

  if (!bestMatch) {
    return fallback;
  }

  return {
    module: bestMatch.module,
    title: bestMatch.title,
  };
}

// ==========================================
// SIDEBAR & NAVIGATION FILTER
// ==========================================

/**
 * Immutable recursive projection.
 *
 * Sidebar và Command Palette phải sử dụng
 * navigation đã được lọc bằng AuthorizationService.
 */
export function filterNavigation(
  items: readonly NavItem[],
  allowed: (policy: AuthorizationPolicy) => boolean,
): NavItem[] {
  return items.flatMap((item) => {
    if (item.hidden || item.isDivider || item.access?.unsupported) {
      return [];
    }

    // Parent không được phép thì không duyệt children.
    if (item.access && !allowed(item.access)) {
      return [];
    }

    const children = item.children?.length ? filterNavigation(item.children, allowed) : [];

    const routeAllowed = !!item.route && !!item.access && allowed(item.access);

    if (!routeAllowed && children.length === 0) {
      return [];
    }

    return [
      {
        ...item,
        route: routeAllowed ? item.route : undefined,
        children: children.length ? children : undefined,
      },
    ];
  });
}

// ==========================================
// ROUTE AUTHORIZATION POLICY
// ==========================================

/**
 * Tra cứu AuthorizationPolicy theo URL.
 *
 * Rules:
 *
 * 1. BUSINESS, MERCHANT và STORE phải được xác định rõ.
 * 2. UNRESOLVED hoặc thiếu context -> deny.
 * 3. Tìm exact route trước context filtering.
 * 4. Nếu không có exact route, lấy prefix cụ thể nhất.
 * 5. Không fallback sang route rộng hơn khi context bị deny.
 * 6. Child phải tuân thủ contexts của parent.
 * 7. Không xác định được policy duy nhất -> deny.
 */
export function policyForRoute(url: string, contextType?: ScopeMode): AuthorizationPolicy {
  const cleanUrl = url.split('?')[0].split('#')[0];

  if (!isResolvedContext(contextType)) {
    return { unsupported: true };
  }
  if (!isResolvedContext(contextType)) {
    return {
      unsupported: true,
    };
  }

  const path = normalizeRoute(url);

  interface RouteMatch {
    item: NavItem;
    exact: boolean;
    length: number;
    ancestors: readonly AuthorizationPolicy[];
  }

  const matches: RouteMatch[] = [];

  function walk(items: readonly NavItem[], ancestors: readonly AuthorizationPolicy[] = []): void {
    for (const item of items) {
      if (item.route) {
        const itemRoute = normalizeRoute(item.route);

        const isExact = path === itemRoute;

        const isPrefix = !isExact && path.startsWith(`${itemRoute}/`);

        if (isExact || isPrefix) {
          matches.push({
            item,
            exact: isExact,
            length: itemRoute.length,
            ancestors,
          });
        }
      }

      if (item.children?.length) {
        const nextAncestors = item.access ? [...ancestors, item.access] : ancestors;

        walk(item.children, nextAncestors);
      }
    }
  }

  walk(POS_ADVANCE_NAVIGATION);

  if (matches.length === 0) {
    return {
      unsupported: true,
    };
  }

  // Exact route được ưu tiên tuyệt đối.
  const exactMatches = matches.filter((match) => match.exact);

  const routeMatches = exactMatches.length ? exactMatches : matches;

  // Chỉ xét những route có độ cụ thể cao nhất.
  const maxLength = Math.max(...routeMatches.map((match) => match.length));

  const mostSpecificMatches = routeMatches.filter((match) => match.length === maxLength);

  // Chỉ chọn policy thuộc Workspace hiện tại.
  const contextMatches = mostSpecificMatches.filter((match) => {
    const contextAllowed = hasContextAccess(match.item.access?.contexts, contextType);

    const parentAllowed = match.ancestors.every((policy) =>
      hasContextAccess(policy.contexts, contextType),
    );

    return contextAllowed && parentAllowed;
  });

  // Không tồn tại hoặc có nhiều policy cùng context.
  if (contextMatches.length !== 1) {
    return {
      unsupported: true,
    };
  }

  const match = contextMatches[0];

  const basePolicy = match.item.access ?? match.ancestors[match.ancestors.length - 1];

  if (
    !basePolicy ||
    basePolicy.unsupported ||
    match.ancestors.some((policy) => policy.unsupported)
  ) {
    return {
      unsupported: true,
    };
  }

  // Hiện tại các parent group chỉ khai báo contexts.
  // Nếu sau này parent có điều kiện quyền riêng,
  // cần hỗ trợ kết hợp policy trước khi cho truy cập.
  const hasAdditionalParentConstraints =
    match.item.access !== undefined &&
    match.ancestors.some(
      (policy) =>
        policy.ownerOnly ||
        policy.managementOnly ||
        policy.availableScope ||
        !!policy.view ||
        !!policy.anyOf?.length ||
        !!policy.allOf?.length,
    );

  if (hasAdditionalParentConstraints) {
    return {
      unsupported: true,
    };
  }

  // Lấy contexts giao nhau giữa parent và child.
  const effectiveContexts = CONTEXTS.ALL.filter(
    (context) =>
      hasContextAccess(basePolicy.contexts, context) &&
      match.ancestors.every((policy) => hasContextAccess(policy.contexts, context)),
  );

  if (!effectiveContexts.includes(contextType)) {
    return {
      unsupported: true,
    };
  }

  return {
    ...basePolicy,
    contexts: effectiveContexts,
  };
}
