import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { map } from 'rxjs/operators';
import { ApiService } from '../systems/api.service';
import { PageQuery, PageResult, SpringPageResponse } from '../../models/pagination.model';
import {
  PolicyDefinition,
  PolicyCatalogDetail,
  PolicyVersion,
  CreatePolicyCommandRequest,
  CreatedPolicyResponse,
  UpdateVersionDraftRequest,
  UpdateVersionDraftResponse,
  PolicyApprovalSubmissionRequest,
  PolicyApprovalDecisionRequest,
  PolicyApprovalActionResponse,
  PolicyApprovalHistoryResponse,
  PolicyAssignmentResponse,
  CreatePolicyAssignmentRequest,
  PolicyDistributionPreviewResponse,
  PolicyVersionProvenanceResponse,
  PolicyAuditEntryResponse,
  RuleTypeSummaryResponse,
  ParameterSchemaResponse,
  PolicySimulationRequest,
  PolicySimulationResponse,
  PolicySearchParams,
} from '../../models/policy.model';

@Injectable({
  providedIn: 'root',
})
export class PolicyService {
  private readonly api = inject(ApiService);
  private readonly endpoint = '/api/v1/policies';

  /**
   * PM-01 / PM-07: Tìm kiếm danh mục chính sách vận hành theo bộ lọc & phân trang Spring Data
   */
  searchCatalog(params: PolicySearchParams): Observable<PageResult<PolicyDefinition>> {
    const queryParams: Record<string, unknown> = {};
    if (params.policyCode) queryParams['policyCode'] = params.policyCode;
    if (params.ruleTypeCode) queryParams['ruleTypeCode'] = params.ruleTypeCode;
    if (params.domainTag) queryParams['domainTag'] = params.domainTag;
    if (params.ownerScope) queryParams['ownerScope'] = params.ownerScope;
    if (params.policyKind) queryParams['policyKind'] = params.policyKind;
    if (params.lifecycleStatus) queryParams['lifecycleStatus'] = params.lifecycleStatus;
    if (params.storeId) queryParams['storeId'] = params.storeId;
    queryParams['page'] = params.page ?? 0;
    queryParams['size'] = params.size ?? 20;
    if (params.sort) queryParams['sort'] = params.sort;
    if (params.direction) queryParams['direction'] = params.direction;

    return this.api
      .get<SpringPageResponse<PolicyDefinition>>(`${this.endpoint}/catalog`, queryParams)
      .pipe(
        map((response) => ({
          items: response.content || [],
          totalElements: response.totalElements || 0,
          page: response.number || 0,
          size: response.size || 20,
          totalPages: response.totalPages || 0,
        })),
      );
  }

  /**
   * PM-01: Lấy chi tiết Policy Catalog (Definition & Version)
   */
  getDetail(policyId: string, versionId: string, at?: string): Observable<PolicyCatalogDetail> {
    const params: Record<string, string> = { versionId };
    if (at) params['at'] = at;
    return this.api.get<PolicyCatalogDetail>(`${this.endpoint}/${policyId}/catalog-detail`, params);
  }

  /**
   * PM-01: Tạo mới Policy Definition kèm Version Draft ban đầu
   */
  createPolicy(request: CreatePolicyCommandRequest): Observable<CreatedPolicyResponse> {
    return this.api.post<CreatedPolicyResponse>(`${this.endpoint}/definitions`, request);
  }

  /**
   * PM-02: Chỉnh sửa trực tiếp PolicyVersion ở trạng thái DRAFT
   */
  updateDraft(
    policyId: string,
    versionId: string,
    request: UpdateVersionDraftRequest,
  ): Observable<UpdateVersionDraftResponse> {
    return this.api.put<UpdateVersionDraftResponse>(
      `${this.endpoint}/${policyId}/versions/${versionId}/draft`,
      request,
    );
  }

  /**
   * PM-02: Tạo bản nháp Version mới từ Version đã PUBLISHED
   */
  createDraftFromVersion(
    policyId: string,
    request: { sourceVersionId: string; reason?: string },
  ): Observable<{ versionId: string; versionNo: number }> {
    return this.api.post<{ versionId: string; versionNo: number }>(
      `${this.endpoint}/${policyId}/versions/from-source`,
      request,
    );
  }

  /**
   * PM-07: Liệt kê toàn bộ phiên bản của một PolicyDefinition
   */
  listVersions(policyId: string): Observable<PolicyVersion[]> {
    return this.api
      .get<{ versions: PolicyVersion[] }>(`${this.endpoint}/${policyId}/versions`)
      .pipe(map((res) => res.versions || []));
  }

  /**
   * PM-07: Chi tiết một Version cụ thể
   */
  getVersionDetail(policyId: string, versionId: string): Observable<PolicyVersion> {
    return this.api.get<PolicyVersion>(`${this.endpoint}/${policyId}/versions/${versionId}`);
  }

  /**
   * PM-07: Lịch sử phiên bản có phân trang
   */
  getVersionHistory(policyId: string, page = 0, size = 20): Observable<PageResult<PolicyVersion>> {
    return this.api
      .get<SpringPageResponse<PolicyVersion>>(`${this.endpoint}/${policyId}/version-history`, {
        page,
        size,
      })
      .pipe(
        map((response) => ({
          items: response.content || [],
          totalElements: response.totalElements || 0,
          page: response.number || 0,
          size: response.size || 20,
          totalPages: response.totalPages || 0,
        })),
      );
  }

  /**
   * PM-03: Gửi duyệt phiên bản DRAFT -> PENDING_APPROVAL
   */
  submitForApproval(
    policyId: string,
    versionId: string,
    request: PolicyApprovalSubmissionRequest,
  ): Observable<PolicyApprovalActionResponse> {
    return this.api.post<PolicyApprovalActionResponse>(
      `${this.endpoint}/${policyId}/versions/${versionId}/submit`,
      request,
    );
  }

  /**
   * PM-03: Phê duyệt phiên bản PENDING_APPROVAL -> APPROVED
   */
  approveVersion(
    policyId: string,
    versionId: string,
    request: PolicyApprovalDecisionRequest,
  ): Observable<PolicyApprovalActionResponse> {
    return this.api.post<PolicyApprovalActionResponse>(
      `${this.endpoint}/${policyId}/versions/${versionId}/approval/approve`,
      request,
    );
  }

  /**
   * PM-03: Từ chối phiên bản PENDING_APPROVAL -> REJECTED
   */
  rejectVersion(
    policyId: string,
    versionId: string,
    request: PolicyApprovalDecisionRequest,
  ): Observable<PolicyApprovalActionResponse> {
    return this.api.post<PolicyApprovalActionResponse>(
      `${this.endpoint}/${policyId}/versions/${versionId}/approval/reject`,
      request,
    );
  }

  /**
   * PM-03: Tra cứu lịch sử phê duyệt của PolicyVersion
   */
  getApprovalHistory(
    policyId: string,
    versionId: string,
  ): Observable<PolicyApprovalHistoryResponse> {
    return this.api.get<PolicyApprovalHistoryResponse>(
      `${this.endpoint}/${policyId}/versions/${versionId}/approval-history`,
    );
  }

  /**
   * PM-05: Phân phối chính sách (Assignment) tới Merchant hoặc Store
   */
  createAssignment(
    policyId: string,
    request: CreatePolicyAssignmentRequest,
  ): Observable<PolicyAssignmentResponse[]> {
    return this.api.post<PolicyAssignmentResponse[]>(
      `${this.endpoint}/${policyId}/assignments`,
      request,
    );
  }

  /**
   * PM-05: Danh sách phân phối theo Policy hoặc toàn bộ Merchant
   */
  listAssignments(
    policyId?: string,
    pageQuery?: PageQuery,
  ): Observable<PageResult<PolicyAssignmentResponse>> {
    const path = policyId
      ? `${this.endpoint}/${policyId}/assignments`
      : `${this.endpoint}/assignments`;
    const params: Record<string, unknown> = {
      page: pageQuery?.page ?? 0,
      size: pageQuery?.size ?? 20,
    };
    return this.api.get<SpringPageResponse<PolicyAssignmentResponse>>(path, params).pipe(
      map((response) => ({
        items: response.content || [],
        totalElements: response.totalElements || 0,
        page: response.number || 0,
        size: response.size || 20,
        totalPages: response.totalPages || 0,
      })),
    );
  }

  /**
   * PM-05: Kích hoạt / Bật phân phối
   */
  enableAssignment(assignmentId: string, reason?: string): Observable<PolicyAssignmentResponse> {
    return this.api.post<PolicyAssignmentResponse>(
      `${this.endpoint}/assignments/${assignmentId}/enable`,
      { reason },
    );
  }

  /**
   * PM-05: Tạm dừng / Vô hiệu hóa phân phối
   */
  disableAssignment(assignmentId: string, reason?: string): Observable<PolicyAssignmentResponse> {
    return this.api.post<PolicyAssignmentResponse>(
      `${this.endpoint}/assignments/${assignmentId}/disable`,
      { reason },
    );
  }

  /**
   * PM-05: Gỡ bỏ phân phối (Unassign)
   */
  unassign(assignmentId: string, reason?: string): Observable<PolicyAssignmentResponse> {
    return this.api.post<PolicyAssignmentResponse>(
      `${this.endpoint}/assignments/${assignmentId}/unassign`,
      { reason },
    );
  }

  /**
   * PM-10: Tra cứu Audit Trail của Policy
   */
  getAuditTrail(
    policyId: string,
    page = 0,
    size = 20,
  ): Observable<PageResult<PolicyAuditEntryResponse>> {
    return this.api
      .get<
        SpringPageResponse<PolicyAuditEntryResponse>
      >(`${this.endpoint}/${policyId}/audit-trail`, { page, size })
      .pipe(
        map((response) => ({
          items: response.content || [],
          totalElements: response.totalElements || 0,
          page: response.number || 0,
          size: response.size || 20,
          totalPages: response.totalPages || 0,
        })),
      );
  }

  /**
   * PM-11: Tra cứu nguồn gốc pháp lý & dấu vân tay nội dung (Provenance)
   */
  getProvenance(policyId: string, versionId: string): Observable<PolicyVersionProvenanceResponse> {
    return this.api.get<PolicyVersionProvenanceResponse>(
      `${this.endpoint}/${policyId}/versions/${versionId}/provenance`,
    );
  }

  /**
   * PM-14: Xem trước tác động và tiền kiểm tra phân phối (Distribution Preview)
   */
  previewDistribution(
    policyId: string,
    assignment: CreatePolicyAssignmentRequest,
  ): Observable<PolicyDistributionPreviewResponse> {
    return this.api.post<PolicyDistributionPreviewResponse>(
      `${this.endpoint}/assignments/preview`,
      { policyId, assignment },
    );
  }

  /**
   * PM-13: Tra cứu danh mục RuleType hệ thống hỗ trợ
   */
  getSupportedRuleTypes(): Observable<RuleTypeSummaryResponse[]> {
    return this.api.get<RuleTypeSummaryResponse[]>(`${this.endpoint}/rule-types`);
  }

  /**
   * PM-13: Lấy Parameter Schema theo RuleType
   */
  getParameterSchema(code: string, schemaVersion = 1): Observable<ParameterSchemaResponse> {
    return this.api.get<ParameterSchemaResponse>(`${this.endpoint}/rule-types/${code}/schema`, {
      schemaVersion,
    });
  }

  /**
   * PM-13: Tiền kiểm tra (preflight validation) tham số
   */
  preflightValidate(request: unknown): Observable<unknown> {
    return this.api.post<unknown>(`${this.endpoint}/validation/preflight`, request);
  }

  /**
   * PM-13: Kiểm tra xung đột quy tắc
   */
  checkConflicts(request: unknown): Observable<unknown> {
    return this.api.post<unknown>(`${this.endpoint}/validation/conflicts`, request);
  }

  /**
   * PM-06: Chạy mô phỏng chính sách (Dry-run Simulation)
   */
  dryRunSimulation(request: PolicySimulationRequest): Observable<PolicySimulationResponse> {
    return this.api.post<PolicySimulationResponse>(`${this.endpoint}/simulation/dry-run`, request);
  }

  /**
   * PM-09: Truy xuất chính sách đang có hiệu lực (Effective Policies)
   */
  getEffectivePolicies(
    ruleTypeCodes: string[],
    storeId?: string,
    effectiveAt?: string,
  ): Observable<unknown> {
    const params: Record<string, string> = {
      ruleTypeCodes: ruleTypeCodes.join(','),
      effectiveAt: effectiveAt ?? new Date().toISOString(),
    };
    if (storeId) params['storeId'] = storeId;
    return this.api.get<unknown>(`${this.endpoint}/effective-context`, params);
  }
}
