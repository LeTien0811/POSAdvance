/**
 * Policy Manager Models & DTOs
 * Matched with backend Spring Data Page, PolicyCatalogModels, PolicyAssignment, and PolicyVersion DTOs.
 */

export type PolicyLifecycleStatus = 'DRAFT' | 'PENDING_APPROVAL' | 'APPROVED' | 'REJECTED' | 'PUBLISHED' | 'SCHEDULED' | 'EXPIRED' | 'ARCHIVED';
export type PolicyOwnerScope = 'SYSTEM' | 'MERCHANT';
export type PolicyTargetScope = 'MERCHANT' | 'STORE';
export type PolicyKind = 'BASE' | 'OVERRIDE' | 'EXTEND' | 'EXCEPTION';
export type PolicyBindingMode = 'PINNED_VERSION' | 'FOLLOW_PUBLISHED';
export type PolicyAssignmentStatus = 'ENABLED' | 'DISABLED' | 'REVOKED';
export type PolicyMergeStrategy = 'HIGHEST_PRIORITY' | 'LOWEST_VALUE' | 'MERCHANT_OVERRIDE_SYSTEM' | 'SYSTEM_MANDATORY_CLAMP';

export interface ParameterDraftInput {
  parameterKey: string;
  valueDecimal?: number | null;
  valueBoolean?: boolean | null;
  valueText?: string | null;
  valueUnit?: string | null;
}

export interface ResolvedPolicyParameter {
  key: string;
  type: string;
  unit?: string | null;
  decimalValue?: number | null;
  booleanValue?: boolean | null;
  textValue?: string | null;
}

export interface ParameterSpecResponse {
  key: string;
  type: 'DECIMAL' | 'BOOLEAN' | 'TEXT' | 'ENUM';
  unit?: string | null;
  required: boolean;
  minimum?: number | null;
  maximum?: number | null;
  allowedValues?: string[];
  description?: string;
  defaultValue?: ParameterDraftInput;
}

export interface ParameterSchemaResponse {
  ruleTypeCode: string;
  schemaVersion: number;
  parameters: ParameterSpecResponse[];
}

export interface RuleTypeSummaryResponse {
  ruleTypeCode: string;
  domain: string;
  description: string;
  defaultPolicyKind: string;
  allowedPolicyKinds: string[];
  defaultMergeStrategy: string;
  allowedMergeStrategies: string[];
  allowedOwnerScopes: string[];
  schemaVersion: number;
  implementationStatus: string;
  resolutionSemantics: string;
}

export interface EffectiveSelection {
  versionId: string;
  versionNo: number;
  versionKind: string;
  status: string;
}

export interface PolicyDefinition {
  policyId: string;
  policyCode: string;
  ruleTypeCode: string;
  policyKind: PolicyKind;
  mergeStrategy: PolicyMergeStrategy;
  ownerScope: PolicyOwnerScope;
  ownerId?: string | null;
  mandatory: boolean;
  createdAt: string;
  effectiveAt?: string | null;
  effectiveVersion?: EffectiveSelection | null;
}

export interface PolicyVersion {
  versionId: string;
  policyId: string;
  versionNo: number;
  revision: number;
  status: PolicyLifecycleStatus;
  versionKind: string;
  windowState?: string;
  effectiveFrom?: string | null;
  effectiveTo?: string | null;
  contentHash?: string;
  parameterSchemaVersion: number;
  formulaCode?: string | null;
  formulaVersion?: number | null;
  approvedAt?: string | null;
  publishedAt?: string | null;
  sourceReferencePresent: boolean;
  schemaStatus?: string;
  parameters: ResolvedPolicyParameter[];
  schema?: ParameterSpecResponse[];
}

export interface PolicyCatalogDetail {
  definition: PolicyDefinition;
  version: PolicyVersion;
}

export interface CreatePolicyCommandRequest {
  policyCode: string;
  policyKind: PolicyKind;
  description: string;
  mandatory?: boolean;
  formulaCode?: string;
  formulaVersion?: number;
  sourcePolicyId?: string;
  mergeStrategy?: string;
  parameters?: ParameterDraftInput[];
  ruleTypeCode: string;
  sourceReference?: string;
  effectiveFrom?: string;
  effectiveTo?: string;
}

export interface CreatedPolicyResponse {
  policyId: string;
  policyCode: string;
  versionId: string;
  versionNo: number;
  status: PolicyLifecycleStatus;
}

export interface UpdateVersionDraftRequest {
  expectedRevision: number;
  reason?: string;
  parameters: ParameterDraftInput[];
}

export interface UpdateVersionDraftResponse {
  policyId: string;
  versionId: string;
  newRevision: number;
  updatedAt: string;
}

export interface PolicyApprovalSubmissionRequest {
  comment?: string;
}

export interface PolicyApprovalDecisionRequest {
  decision: 'APPROVED' | 'REJECTED';
  comment?: string;
}

export interface PolicyApprovalActionResponse {
  policyId: string;
  versionId: string;
  status: PolicyLifecycleStatus;
  actionBy: string;
  actionAt: string;
  comment?: string;
}

export interface PolicyApprovalHistoryItemResponse {
  action: string;
  actorId: string;
  actorName?: string;
  actionAt: string;
  comment?: string;
  fromStatus: string;
  toStatus: string;
}

export interface PolicyApprovalHistoryResponse {
  policyId: string;
  versionId: string;
  history: PolicyApprovalHistoryItemResponse[];
}

export interface PolicyAssignmentResponse {
  assignmentId: string;
  policyId: string;
  merchantId: string;
  targetScope: PolicyTargetScope;
  targetStoreId?: string | null;
  bindingMode: PolicyBindingMode;
  pinnedVersionId?: string | null;
  status: PolicyAssignmentStatus;
  effectiveFrom?: string | null;
  effectiveTo?: string | null;
  revision: number;
  createdBy?: string;
  createdAt: string;
  updatedBy?: string;
  updatedAt?: string;
  revokedBy?: string;
  revokedAt?: string;
}

export interface CreatePolicyAssignmentRequest {
  targetScope: PolicyTargetScope;
  targetStoreId?: string | null;
  bindingMode: PolicyBindingMode;
  pinnedVersionId?: string | null;
  effectiveFrom?: string;
  effectiveTo?: string;
}

export interface PolicyDistributionPreviewResponse {
  policyId: string;
  preflightStatus: string;
  impactSimulationStatus: string;
  assignmentCount: number;
  eligibleVersionIds: string[];
  diagnostics: string[];
  warnings: string[];
}

export interface PolicyVersionProvenanceResponse {
  policyId: string;
  versionId: string;
  versionNo: number;
  status: string;
  sourcePolicyId?: string;
  basedOnSourceVersionId?: string;
  parameterSchemaVersion: number;
  formulaCode?: string;
  formulaVersion?: number;
  storedContentHash?: string;
  computedContentHash?: string;
  contentHashStatus?: string;
  approvalHashStatus?: string;
  publicationAuditCount: number;
  sourceReferencePresent: boolean;
  sourceReferenceFingerprint?: string;
  sourceReferenceReviewStatus?: string;
  effectiveFrom?: string;
  effectiveTo?: string;
}

export interface PolicyAuditEntryResponse {
  auditId: string;
  policyId: string;
  versionId?: string;
  assignmentId?: string;
  actorId: string;
  actorType: string;
  action: string;
  occurredAt: string;
  changesSummary?: string;
  details?: Record<string, unknown>;
}

export interface PolicySimulationRequest {
  ruleTypeCode: string;
  storeId?: string;
  effectiveAt: string;
  candidateParameters?: ParameterDraftInput[];
  contextFacts?: Record<string, unknown>;
}

export interface PolicySimulationResponse {
  ruleTypeCode: string;
  resolvedStatus: string;
  appliedPolicyId?: string;
  appliedVersionId?: string;
  effectiveParameters: Record<string, unknown>;
  evaluatedRules: Array<{
    policyId: string;
    versionNo: number;
    ruleTypeCode: string;
    matched: boolean;
    reason?: string;
  }>;
  simulationTimestamp: string;
}

export interface PolicySearchParams {
  policyCode?: string;
  ruleTypeCode?: string;
  domainTag?: string;
  ownerScope?: PolicyOwnerScope;
  policyKind?: PolicyKind;
  lifecycleStatus?: PolicyLifecycleStatus;
  storeId?: string;
  page?: number;
  size?: number;
  sort?: string;
  direction?: 'ASC' | 'DESC';
}
