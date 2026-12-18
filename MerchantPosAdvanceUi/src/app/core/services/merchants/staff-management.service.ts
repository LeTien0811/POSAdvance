import { HttpContext } from '@angular/common/http';
import { WORKSPACE_CONTEXT_TARGET } from '../../auth-http-context';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { map } from 'rxjs/operators';
import { ApiService } from '../systems/api.service';
import { PageResult } from '../../models/pagination.model';
import { PrimeTableAdapter } from '../../../shared/utils/prime-table.adapter';

export type MembershipStatus = 'INACTIVE' | 'CLOSED' | 'ACTIVE' | 'SUSPENDED' | 'TERMINATED';
export type BusinessRole = 'STORE_MANAGER' | 'CASHIER' | 'INVENTORY_STAFF' | 'ACCOUNTANT';
export type StaffingRequestType = 'NEW_HIRE' | 'INTERNAL_TRANSFER';
export type RequestStatus = 'PENDING' | 'APPROVED' | 'REJECTED';
export type IncidentType = 'WARNING' | 'WRITTEN_WARNING' | 'SUSPENSION' | 'TERMINATION_RECOMMENDATION';

/**
 * Phản hồi chi tiết cơ sở phân công cho nhân viên theo Backend Contract
 */
export interface MemberStoreResponse {
  storeId: string;
  storeName: string;
  storeAddress?: string;
  storePhone?: string;
  effectiveFrom?: string;
  effectiveTo?: string;
}

/** Kiểu dữ liệu của fixture danh bạ cũ. */
export interface MerchantMemberResponse {
  roles?: {roleId: string; code: string; name: string}[];
  membershipId: string;
  firstName: string;
  lastName: string;
  email: string;
  phone: string;
  status: string;
  membershipType: string;
  joinedAt: string;
  stores: MemberStoreResponse[];
}

export interface MerchantMemberQueryParams {
  keyword?: string;
  membershipType?: string;
  status?: string;
  page?: number;
  size?: number;
  sort?: string;
}

export interface StaffDirectoryEntry {
  work: {
    workingId: string;
    memberId: string;
    workingSpaceId: string;
    scope: 'ALL' | 'GROUP' | 'MERCHANT' | 'STORE';
    memberType: string;
    roleId: string;
    workingStart: string;
    status: string;
  };
  memberStatus: string | null;
  displayName: string | null;
}

export interface StaffDirectoryQuery {
  contextType: 'GROUP' | 'MERCHANT' | 'STORE';
  scope: 'ALL' | 'GROUP' | 'MERCHANT' | 'STORE';
  spaceId: string;
  keyword: string;
  page: number;
  size: number;
}

export interface StaffMember {
  id: string;
  fullName: string;
  phone: string;
  email: string;
  businessRole: BusinessRole;
  storeId: string;
  storeName: string;
  status: MembershipStatus;
  joinedDate: string;
  avatarUrl?: string;
  incidentCount?: number;
}

export interface StoreStaffGroup {
  storeId: string;
  storeName: string;
  address: string;
  totalStaff: number;
  activeStaff: number;
  suspendedStaff: number;
  terminatedStaff: number;
  staffList: StaffMember[];
}

export interface StaffingRequest {
  requestId: string;
  storeId: string;
  storeName: string;
  requestedBy: string;
  requestedRole: BusinessRole;
  quantity: number;
  reason: string;
  requestType: StaffingRequestType;
  status: RequestStatus;
  createdAt: string;
  reviewedBy?: string;
  reviewedAt?: string;
  targetStaffId?: string;
  targetStaffName?: string;
}

export interface StoreAssignment {
  id: string;
  staffId: string;
  staffName: string;
  fromStoreId?: string;
  fromStoreName?: string;
  toStoreId: string;
  toStoreName: string;
  status: 'ACTIVE' | 'TEMPORARILY_INACTIVE' | 'ENDED';
  assignedAt: string;
  note?: string;
}

export interface DisciplinaryAction {
  id: string;
  staffId: string;
  staffName: string;
  storeName: string;
  incidentType: IncidentType;
  reason: string;
  status: 'PENDING_REVIEW' | 'APPROVED' | 'REJECTED';
  proposedBy: string;
  createdAt: string;
  reviewedBy?: string;
  reviewedAt?: string;
}

export interface PromotionRequest {
  id: string;
  staffId: string;
  staffName: string;
  storeName: string;
  currentRole: BusinessRole;
  proposedRole: BusinessRole;
  reason: string;
  achievement: string;
  status: 'PENDING_REVIEW' | 'APPROVED' | 'REJECTED';
  proposedBy: string;
  createdAt: string;
  reviewedBy?: string;
  reviewedAt?: string;
}

@Injectable({
  providedIn: 'root',
})
export class StaffManagementService {
  private readonly apiService = inject(ApiService);

  private readonly baseUrl = '/api/v1/merchants/staff';

  getDirectory(query: StaffDirectoryQuery): Observable<PageResult<StaffDirectoryEntry>> {
    // MEM-15: endpoint directory dùng chung, scope ép từ actor ở backend,
    // client không gửi spaceId. Ánh xạ hàng phẳng về StaffDirectoryEntry cũ.
    return this.apiService.get<unknown>('/api/v1/members/directory', {
      level: query.scope, keyword: query.keyword, page: query.page, size: query.size,
    }, undefined, { context: new HttpContext().set(WORKSPACE_CONTEXT_TARGET, {
      type: query.contextType, id: query.spaceId,
    }) }).pipe(
      map(response => {
        const page = PrimeTableAdapter.toPageResult<any>(response, query.page, query.size);
        return { ...page, items: page.items.map((row: any) => ({
          work: {
            workingId: row.memberId, memberId: row.memberId,
            workingSpaceId: row.workingSpaceId, scope: row.level,
            memberType: '', roleId: row.roleId, workingStart: '', status: row.status,
          },
          memberStatus: row.status, displayName: row.displayName,
        })) } as PageResult<StaffDirectoryEntry>;
      }),
    );
  }

  /**
   * Lấy danh sách toàn bộ nhân viên (Owner thấy toàn bộ, Store Manager thấy theo Store)
   */
  getStaffMembers(storeId?: string): Observable<StaffMember[]> {
    const url = storeId ? `${this.baseUrl}?storeId=${storeId}` : this.baseUrl;
    return this.apiService.get<StaffMember[]>(url);
  }

  /**
   * Lấy danh sách nhân viên gom nhóm theo Store (cho giao diện phân cấp Store Managerment / Staff Directory)
   */
  getStoreStaffGroups(): Observable<StoreStaffGroup[]> {
    return this.apiService.get<StoreStaffGroup[]>(`${this.baseUrl}/groups`);
  }

  /**
   * Lấy danh sách yêu cầu tuyển dụng / điều chuyển nhân sự (Staffing Requests)
   */
  getStaffingRequests(storeId?: string, status?: RequestStatus): Observable<StaffingRequest[]> {
    let url = `${this.baseUrl}/requests`;
    const params: string[] = [];
    if (storeId) params.push(`storeId=${storeId}`);
    if (status) params.push(`status=${status}`);
    if (params.length > 0) url += `?${params.join('&')}`;
    return this.apiService.get<StaffingRequest[]>(url);
  }

  /**
   * Tạo yêu cầu nhân sự mới (Store Manager yêu cầu NEW_HIRE hoặc INTERNAL_TRANSFER)
   */
  createStaffingRequest(payload: Partial<StaffingRequest>): Observable<StaffingRequest> {
    return this.apiService.post<StaffingRequest>(`${this.baseUrl}/requests`, payload);
  }

  /**
   * Owner duyệt hoặc từ chối yêu cầu nhân sự
   */
  reviewStaffingRequest(
    requestId: string,
    action: 'APPROVED' | 'REJECTED',
    note?: string,
  ): Observable<StaffingRequest> {
    return this.apiService.patch<StaffingRequest>(`${this.baseUrl}/requests/${requestId}/review`, {
      action,
      note,
    });
  }

  /**
   * Thêm nhân viên mới trực tiếp (Staff Onboarding)
   */
  createStaffMember(payload: Partial<StaffMember>): Observable<StaffMember> {
    return this.apiService.post<StaffMember>(this.baseUrl, payload);
  }

  /**
   * Điều chuyển nhân viên sang cửa hàng khác (Store Assignment)
   */
  transferStaff(payload: Partial<StoreAssignment>): Observable<StoreAssignment> {
    return this.apiService.post<StoreAssignment>(`${this.baseUrl}/assignments`, payload);
  }

  /**
   * Tạo đề xuất kỷ luật / cảnh cáo nhân viên (Disciplinary Action)
   */
  createDisciplinaryAction(payload: Partial<DisciplinaryAction>): Observable<DisciplinaryAction> {
    return this.apiService.post<DisciplinaryAction>(`${this.baseUrl}/discipline`, payload);
  }

  /**
   * Tạo đề xuất thăng chức (Promotion Request)
   */
  createPromotionRequest(payload: Partial<PromotionRequest>): Observable<PromotionRequest> {
    return this.apiService.post<PromotionRequest>(`${this.baseUrl}/promotions`, payload);
  }
}
