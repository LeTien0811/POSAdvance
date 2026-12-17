import { ScopeMode } from '../../shared/interfaces/scope-mode.interface';
import { MembershipDomain } from '../services/merchants/workspace-request-context.service';

export interface AuthorizationPolicy {
  view?: string;
  viewAction?: string;
  contexts?: readonly ScopeMode[];
  anyOf?: readonly string[];
  allOf?: readonly string[];
  managementOnly?: boolean;
  ownerOnly?: boolean;
  availableScope?: boolean;
  unsupported?: boolean;
}
export interface PermissionDefinition {
  code: string;
  resource: string;
  action: string;
}
export interface AuthorizedStore {
  storeId: string;
  storeName: string;
}
export interface WorkspaceViews {
  merchantId: string;
  storeId: string | null;
  membershipId: string;
  membershipType: string;
  membershipDomain?: MembershipDomain | null;
  membershipScope: string;
  owner: boolean;
  merchantViewAllowed: boolean;
  businessViewAllowed: boolean;
  stores: AuthorizedStore[];
  groupId: string | null;
  subjectId?: string | null;
  views: ReadonlyArray<{ id: string; actions: readonly string[] }>;
}
export interface WorkspaceAuthorization {
  viewIds?: readonly string[];
  viewActions?: Readonly<Record<string, readonly string[]>>;
  groupId?: string | null;
  membershipType: string;
  membershipDomain?: MembershipDomain | null;
  merchantId: string;
  membershipId: string;
  subjectId?: string | null;
  storeId: string | null;
  merchantViewAllowed: boolean;
  businessViewAllowed: boolean;
  membershipScope: string;
  owner: boolean;
  availablePermissions: string[];
  stores: AuthorizedStore[];
  roles: string[];
  permissions: PermissionDefinition[];
}
export function evaluatePolicy(
  policy: AuthorizationPolicy | undefined,
  codes: ReadonlySet<string>,
  management: boolean,
  owner: boolean,
): boolean {
  if (
    !policy ||
    policy.unsupported ||
    policy.view ||
    (policy.managementOnly && !management) ||
    (policy.ownerOnly && !owner)
  )
    return false;
  return (
    (!policy.anyOf?.length || policy.anyOf.some((p) => codes.has(p))) &&
    (!policy.allOf?.length || policy.allOf.every((p) => codes.has(p)))
  );
}
