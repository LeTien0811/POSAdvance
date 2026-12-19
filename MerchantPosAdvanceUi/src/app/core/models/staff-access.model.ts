import { permissionLabel } from './permission-labels';
export interface BackendPage<T> { content: T[]; totalElements: number; totalPages: number; number: number; }
export interface SystemPermission { permissionId: string; code: string; resource: string; action: string; description: string; status: string; permissionScope?: 'STORE' | 'MERCHANT' | 'GROUP' | 'BUSINESS' | 'SYSTEM'; delegable?: boolean; grantable?: boolean; redelegable?: boolean; requiredCapability?: string | null; systemOnly?: boolean; grantClassification?: string | null; disabledReason?: string | null; version?: number; }
export interface BusinessRoleDefinition { roleId: string; merchantId: string | null; code: string; name: string; description: string; roleScope: 'SYSTEM' | 'BUSINESS' | 'GROUP' | 'MERCHANT' | 'STORE'; status: string; createdBy: string | null; createdAt: string; version: number; assignedStaffCount: number; assignmentCountAvailable?: boolean; editable: boolean; statusEditable: boolean; assignable: boolean; permissions: SystemPermission[];
  // Commit 2/3 customer role: Backend tính theo WorkingContext + stewardship,
  // FE không tự suy. holderCount chỉ đếm người giữ trong nhánh context.
  sourceKind?: 'SYSTEM_TEMPLATE' | 'ORGANIZATION'; ownerScope?: string | null; ownerId?: string | null; ownerName?: string | null;
  createdScope?: string | null; createdSpaceId?: string | null; createdSpaceName?: string | null; sourceRoleId?: string | null;
  holderCount?: number; copyable?: boolean; disabledReason?: string | null;
  updatedInPlace?: boolean; copiedToNewRole?: boolean; }
export interface RoleCommand { code?: string; name: string; description: string; roleScope?: 'GROUP' | 'MERCHANT' | 'STORE'; permissionCodes: {permissionId: string}[]; version?: number; }
export interface AssignableRole { roleId: string; code: string; name: string; roleScope: string; version: number; permissions: Pick<SystemPermission, 'permissionId' | 'code' | 'resource' | 'action' | 'description'>[]; }
export interface StaffAccess { membershipId: string; merchantId: string; status: string; version: number; roles: AssignableRole[]; effectivePermissions: string[]; storeIds: string[]; }
export interface MerchantAssignmentFacts {
  merchantMembershipAssignmentId: string;
  merchantMembershipId: string;
  merchantId: string;
  assignmentVersion: number;
  workingScope: string;
  workingStatus: string;
}
export interface ApprovalPending { code: 'APPROVAL_PENDING'; requestId: string; status: string; }

export interface RoleAudit { auditId: string; actorMembershipId: string | null; actorIdentityId: string | null; actorKind: string; targetMembershipId: string | null; roleId: string | null; permissionId: string | null; action: string; beforeState: string; afterState: string; reason: string | null; createdAt: string; correlationId: string; }
export interface StaffInvitation { merchantName: string; invitationId: string; merchantId: string; email: string; firstName: string; lastName: string; phone: string; roleVersions: Record<string, number>; storeIds: string[]; status: string; expiresAt: string; invitedBy: string; acceptedMembershipId: string | null; deliveryStatus: string; deliveryAttempts: number; deliveryErrorCode: string | null; createdAt: string; version: number; responseSupported?: boolean; declineSupported?: boolean; }
export interface InviteStaffCommand { firstName: string; lastName: string; email: string; phone: string; roleIds: string[]; storeIds: string[]; membershipScope: 'MERCHANT' | 'STORE'; }
export function permissionPreview(roles: AssignableRole[], selectedIds: readonly string[]): string[] {
  const selected = new Set(selectedIds);
  return [...new Set(roles.filter(role => selected.has(role.roleId)).flatMap(role => role.permissions.map(p => p.code)))].sort();
}
export function permissionGroups(permissions: SystemPermission[]): {resource: string; permissions: SystemPermission[]}[] {
  const groups = new Map<string, SystemPermission[]>();
  permissions.forEach(p => groups.set(p.resource, [...(groups.get(p.resource) ?? []), p]));
  return [...groups].sort(([a], [b]) => a.localeCompare(b)).map(([resource, permissions]) => ({resource, permissions}));
}

/** Nhãn tiếng Việt cho preview quyền hiệu lực (permissionPreview giữ code cho audit). */
export function permissionPreviewLabels(roles: AssignableRole[], selectedIds: readonly string[]): string[] {
  const selected = new Set(selectedIds);
  return [...new Set(roles.filter(role => selected.has(role.roleId))
    .flatMap(role => role.permissions.map(permissionLabel)))].sort();
}

export const CAPABILITY_LABELS: Record<string, string> = { ACCOUNTING: 'Kế toán', INVENTORY: 'Kho', FINANCE: 'Tài chính', SALES: 'Bán hàng' };
export function capabilityLabel(code?: string | null): string | null { return code ? (CAPABILITY_LABELS[code] ?? code) : null; }
