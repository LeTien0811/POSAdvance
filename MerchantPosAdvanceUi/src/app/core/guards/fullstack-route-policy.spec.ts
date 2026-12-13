import { evaluatePolicy } from '../authorization/authorization.model';
import { policyForRoute } from '../../layouts/dashboard_layout/models/dashboard.navigation';
import { PERMISSIONS as P } from '../authorization/permissions';

describe('FS route policy uses the existing navigation SSOT with Permission Catalog V2', () => {
  const allowed = (
    url: string,
    codes: string[],
    owner = false,
    contextType?: 'BUSINESS' | 'MERCHANT' | 'STORE',
  ) => evaluatePolicy(policyForRoute(url, contextType), new Set(codes), owner, owner);

  it('keeps excel-templates unsupported while allowing store forms under reconciliation permission', () => {
    expect(allowed('/dashboard/excel-templates', [P.FINANCE.PAYMENT_DIRECTORY], false, 'MERCHANT')).toBe(false);
    expect(allowed('/dashboard/store-forms', [P.FINANCE.FINANCE_EXCEL_RECONCILIATION], false, 'STORE')).toBe(true);
  });

  it('requires payment reconciliation and payment directory for reconciliation route', () => {
    expect(allowed('/dashboard/settlements/reconciliation', [P.FINANCE.PAYMENT_RECONCILIATION], false, 'MERCHANT')).toBe(false);
    expect(
      allowed('/dashboard/settlements/reconciliation', [P.FINANCE.PAYMENT_RECONCILIATION, P.FINANCE.PAYMENT_DIRECTORY], false, 'MERCHANT'),
    ).toBe(true);
    expect(
      allowed(
        '/dashboard/settlements/draft-tax-data',
        [P.ACCOUNTING.TAX_REPORT, P.ACCOUNTING.TAX_EVIDENCE_VIEW, P.ORDER.DIRECTORY, P.FINANCE.PAYMENT_DIRECTORY],
        false,
        'MERCHANT',
      ),
    ).toBe(true);
  });

  it('allows the returns route for explicit intake/inspect/payout capabilities', () => {
    for (const p of [P.ORDER.RETURN_REQUEST, P.ORDER.RETURN_INSPECTION, P.FINANCE.REFUND_DISBURSEMENT]) {
      expect(allowed('/dashboard/orders/returns', [p], false, 'STORE')).toBe(true);
    }
  });

  it('does not infer a tax activation route or unauthorized permission from TAX_PROFILE_VIEW', () => {
    expect(allowed('/dashboard/tax-profiles', [P.ACCOUNTING.TAX_PROFILE_VIEW], false, 'MERCHANT')).toBe(true);
    expect(allowed('/dashboard/tax-activation', [P.ACCOUNTING.TAX_PROFILE_VIEW], false, 'MERCHANT')).toBe(false);
    expect(allowed('/dashboard/settlements/cash-shifts', [P.ACCOUNTING.TAX_PROFILE_VIEW], false, 'STORE')).toBe(false);
  });
});
