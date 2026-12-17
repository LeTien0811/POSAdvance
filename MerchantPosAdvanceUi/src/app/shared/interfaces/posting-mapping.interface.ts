/** DEC-ACC-03: mapping tài khoản ghi sổ theo phiên bản; merchant từ WorkingContext phía server. */
export interface PostingAccountMapping {
  id: string; eventType: string; policyVersion: string;
  cashAccountCode: string; bankAccountCode: string; revenueAccountCode: string;
  vatOutputAccountCode: string; cogsAccountCode?: string | null;
  inventoryAccountCode?: string | null; receivableAccountCode?: string | null; salesReturnsAccountCode?: string | null; refundClearingAccountCode?: string | null;
  status: 'DRAFT' | 'APPROVED' | 'RETIRED' | string;
  effectiveFrom: string; effectiveTo?: string | null;
  approvedBy?: string | null; approvedAt?: string | null;
}
export interface CreatePostingAccountMapping {
  policyVersion: string; cashAccountCode: string; bankAccountCode: string;
  revenueAccountCode: string; vatOutputAccountCode: string;
  cogsAccountCode?: string | null; inventoryAccountCode?: string | null;
  receivableAccountCode?: string | null; salesReturnsAccountCode?: string | null; refundClearingAccountCode?: string | null;
  effectiveFrom: string; effectiveTo?: string | null;
}
