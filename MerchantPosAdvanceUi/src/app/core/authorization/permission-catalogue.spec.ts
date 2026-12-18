import catalogue from './permission-catalogue.json';
import {
  POS_ADVANCE_NAVIGATION,
  policyForRoute,
  type NavItem,
} from '../../layouts/dashboard_layout/models/dashboard.navigation';
import type { AuthorizationPolicy } from './authorization.model';

interface CatalogueEntry { code: string; domain: string; status: string }
const entries = catalogue as CatalogueEntry[];
const byCode = new Map(entries.map((e) => [e.code, e]));

// Mã legacy menu/route đang dùng nhưng chưa có trong seed catalogue BE.
// Xóa dần khi migrate sang mã canonical đã seed (WC-04 cuốn chiếu);
// hai test cuối bắt allowlist thừa cả hai chiều để danh sách chỉ thu hẹp.
const LEGACY_ALLOWLIST = new Set([
  'BUSINESS_OVERVIEW', 'CASH_FLOW_REPORT', 'CASH_SHIFT_APPROVAL',
  'CATEGORY_CATALOG', 'FINANCE_EXCEL_RECONCILIATION', 'KPI_ASSIGNMENT',
  'KPI_MANAGEMENT', 'KPI_OVERVIEW', 'KPI_PERFORMANCE_REPORT',
  'MEMBERSHIP_MANAGEMENT', 'MERCHANT_CONFIGURATION', 'ORDER_CANCELLATION',
  'ORDER_DIRECTORY', 'ORDER_RETURN_APPROVAL', 'ORDER_RETURN_INSPECTION',
  'ORDER_RETURN_REQUEST', 'POLICY_CATALOG', 'PRODUCT_CATALOG',
  'PRODUCT_STORE_CONFIGURATION', 'REFUND_APPROVAL', 'REFUND_DISBURSEMENT',
  'REFUND_HISTORY', 'STOCK_TRANSFER_DISPATCH', 'STOCK_TRANSFER_MANAGEMENT',
  'STOCK_TRANSFER_RECEIVING', 'STOCK_TRANSFER_REVERSAL', 'TAX_EVIDENCE_VIEW',
  'TAX_PROFILE_VIEW', 'WORK_QUEUE',
]);

function policyCodes(policy: AuthorizationPolicy | undefined, into: Set<string>): void {
  // Chỉ đối chiếu permission thật, bỏ view/viewAction (lớp projection cũ).
  for (const code of [...(policy?.allOf ?? []), ...(policy?.anyOf ?? [])]) into.add(code);
}

function collectCodes(): Set<string> {
  const codes = new Set<string>();
  const walk = (items: readonly NavItem[]): void => {
    for (const item of items) {
      policyCodes(item.access, codes);
      if (item.route) policyCodes(policyForRoute(item.route), codes);
      walk(item.children ?? []);
    }
  };
  walk(POS_ADVANCE_NAVIGATION);
  return codes;
}

describe('permission catalogue cross-check (WC-04)', () => {
  it('snapshot sắp xếp alphabetical và không trùng mã', () => {
    const codes = entries.map((e) => e.code);
    // Comparator tường minh, dùng chung với export-permission-catalogue.mjs
    // và PermissionCatalogueSnapshotTest: '_' đứng trước chữ cái nên
    // MEMBER_* xếp trước MEMBERSHIP_* và STOCK_* xếp trước STOCKTAKE.
    const compareCodes = (a: string, b: string): number => {
      const x = a.replaceAll('_', ' ');
      const y = b.replaceAll('_', ' ');
      return x < y ? -1 : x > y ? 1 : 0;
    };
    expect(codes).toEqual([...codes].sort(compareCodes));
    expect(new Set(codes).size).toBe(codes.length);
  });

  it('mọi mã menu/route đều có trong catalogue hoặc allowlist legacy', () => {
    const unknown = [...collectCodes()].filter(
      (code) => !byCode.has(code) && !LEGACY_ALLOWLIST.has(code),
    );
    expect(unknown).toEqual([]);
  });

  it('không gán mã SYSTEM (domain ADMIN) hoặc INACTIVE vào Merchant Portal', () => {
    const invalid = [...collectCodes()].filter((code) => {
      const entry = byCode.get(code);
      return entry && (entry.domain === 'ADMIN' || entry.status !== 'ACTIVE');
    });
    expect(invalid).toEqual([]);
  });

  it('allowlist không thừa chiều 1: mã không còn dùng ở menu/route phải xóa', () => {
    const used = collectCodes();
    const unused = [...LEGACY_ALLOWLIST].filter((code) => !used.has(code));
    expect(unused).toEqual([]);
  });

  it('allowlist không thừa chiều 2: mã đã seed vào catalogue phải gỡ khỏi allowlist', () => {
    const seeded = [...LEGACY_ALLOWLIST].filter((code) => byCode.has(code));
    expect(seeded).toEqual([]);
  });
});
